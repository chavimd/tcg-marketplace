package com.tcg.catalogservice.integracion;

import com.tcg.catalogservice.dto.CheckoutRequest;
import com.tcg.catalogservice.dto.CheckoutResult;
import com.tcg.catalogservice.dto.OrdenResponse;
import com.tcg.catalogservice.service.TiendaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checkout contra PostgreSQL real: el esquema sale de las migraciones Flyway de
 * auth-service y Hibernate lo valida (ddl-auto: validate), igual que en producción.
 * Cubre lo que los mocks no pueden: el bloqueo FOR UPDATE, el índice único de
 * idempotencia y las consultas JPQL reales.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.flyway.locations=filesystem:../auth-service/src/main/resources/db/migration",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class TiendaIntegrationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    private static final CheckoutRequest PEDIDO = new CheckoutRequest("QR_BOLIVIA", "Av. Siempre Viva 742", null);

    @Autowired
    private TiendaService tiendaService;

    @Autowired
    private JdbcTemplate jdbc;

    private long juegoId;

    @BeforeEach
    void limpiarBase() {
        jdbc.execute("TRUNCATE usuarios, juegos_tcg RESTART IDENTITY CASCADE");
        juegoId = jdbc.queryForObject(
                "INSERT INTO juegos_tcg (nombre) VALUES ('Pokemon') RETURNING id", Long.class);
    }

    @Test
    void checkoutDescuentaStockVaciaElCarritoYGuardaLaOrden() {
        long bob = usuario("bob");
        long producto = producto("Booster Evoluciones", "180.00", 5);
        alCarrito(bob, producto, 2);

        CheckoutResult resultado = tiendaService.checkout(bob, PEDIDO, "clave-1");

        assertTrue(resultado.creado());
        OrdenResponse orden = resultado.orden();
        assertEquals("PENDIENTE", orden.estado());
        assertEquals(0, new BigDecimal("360.00").compareTo(orden.total()));
        assertEquals(3, stock(producto));
        assertEquals(0, itemsEnCarrito(bob));
    }

    @Test
    void repetirLaClaveDevuelveLaMismaOrdenSinDescontarDeNuevo() {
        long bob = usuario("bob");
        long producto = producto("Booster Evoluciones", "180.00", 5);
        alCarrito(bob, producto, 1);

        CheckoutResult primero = tiendaService.checkout(bob, PEDIDO, "clave-repetida");
        CheckoutResult segundo = tiendaService.checkout(bob, PEDIDO, "clave-repetida");

        assertTrue(primero.creado());
        assertFalse(segundo.creado());
        assertEquals(primero.orden().id(), segundo.orden().id());
        assertEquals(4, stock(producto));
        assertEquals(1, ordenesDe(bob));
    }

    @Test
    void dosCompradoresPorLaUltimaUnidadSoloUnoGana() throws Exception {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long producto = producto("Mystery Box", "250.00", 1);
        alCarrito(bob, producto, 1);
        alCarrito(carol, producto, 1);

        List<Object> resultados = enParalelo(
                () -> tiendaService.checkout(bob, PEDIDO, "bob-1"),
                () -> tiendaService.checkout(carol, PEDIDO, "carol-1"));

        long exitos = resultados.stream().filter(CheckoutResult.class::isInstance).count();
        long sinStock = resultados.stream()
                .filter(r -> r instanceof ResponseStatusException e && e.getStatusCode().value() == 409)
                .count();
        assertEquals(1, exitos, () -> "Resultados: " + resultados);
        assertEquals(1, sinStock, () -> "Resultados: " + resultados);
        assertEquals(0, stock(producto));
    }

    @Test
    void cancelarUnPedidoPendienteDevuelveElStock() {
        long bob = usuario("bob");
        long producto = producto("Bundle Horizontes", "120.00", 4);
        alCarrito(bob, producto, 3);
        OrdenResponse orden = tiendaService.checkout(bob, PEDIDO, null).orden();
        assertEquals(1, stock(producto));

        OrdenResponse cancelada = tiendaService.cancelOrder(bob, orden.id());

        assertEquals("CANCELADA", cancelada.estado());
        assertEquals(4, stock(producto));
    }

    @Test
    void misPedidosSePaginanDelMasNuevoAlMasViejo() {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long producto = producto("Sobre Magic", "30.00", 50);
        List<Long> idsDeBob = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            alCarrito(bob, producto, 1);
            idsDeBob.add(tiendaService.checkout(bob, PEDIDO, "bob-" + i).orden().id());
        }
        alCarrito(carol, producto, 1);
        tiendaService.checkout(carol, PEDIDO, "carol-0");

        Page<OrdenResponse> primera = tiendaService.myOrders(bob, 0, 10);
        Page<OrdenResponse> segunda = tiendaService.myOrders(bob, 1, 10);

        assertEquals(12, primera.getTotalElements());
        assertEquals(2, primera.getTotalPages());
        assertEquals(10, primera.getContent().size());
        assertEquals(2, segunda.getContent().size());
        assertEquals(idsDeBob.get(11), primera.getContent().get(0).id());
        assertEquals(idsDeBob.get(0), segunda.getContent().get(1).id());
    }

    @Test
    void sinStockSuficienteElCheckoutFallaYNoTocaNada() {
        long bob = usuario("bob");
        long producto = producto("Booster Box", "900.00", 1);
        alCarrito(bob, producto, 2);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> tiendaService.checkout(bob, PEDIDO, "clave-x"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(1, stock(producto));
        assertEquals(1, itemsEnCarrito(bob));
        assertEquals(0, ordenesDe(bob));
    }

    // --- datos de prueba ---

    private long usuario(String username) {
        return jdbc.queryForObject(
                "INSERT INTO usuarios (username, email, password_hash) VALUES (?, ?, 'x') RETURNING id",
                Long.class, username, username + "@test.local");
    }

    private long producto(String nombre, String precio, int stock) {
        return jdbc.queryForObject("""
                INSERT INTO producto_sellado_catalogo (juego_id, nombre, tipo_producto, precio_referencia, stock)
                VALUES (?, ?, 'SOBRE', ?, ?) RETURNING id
                """, Long.class, juegoId, nombre, new BigDecimal(precio), stock);
    }

    private void alCarrito(long usuarioId, long productoId, int cantidad) {
        jdbc.update("INSERT INTO carrito (usuario_id) VALUES (?) ON CONFLICT (usuario_id) DO NOTHING", usuarioId);
        jdbc.update("""
                INSERT INTO carrito_item (carrito_id, producto_id, cantidad)
                SELECT id, ?, ? FROM carrito WHERE usuario_id = ?
                """, productoId, cantidad, usuarioId);
    }

    private int stock(long productoId) {
        return jdbc.queryForObject("SELECT stock FROM producto_sellado_catalogo WHERE id = ?", Integer.class, productoId);
    }

    private int itemsEnCarrito(long usuarioId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM carrito_item ci JOIN carrito c ON c.id = ci.carrito_id
                WHERE c.usuario_id = ?
                """, Integer.class, usuarioId);
    }

    private int ordenesDe(long usuarioId) {
        return jdbc.queryForObject("SELECT count(*) FROM ordenes WHERE comprador_id = ?", Integer.class, usuarioId);
    }

    /** Lanza las tareas a la vez y devuelve el resultado o la excepción de cada una. */
    @SafeVarargs
    private static List<Object> enParalelo(Callable<?>... tareas) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tareas.length);
        CountDownLatch largada = new CountDownLatch(1);
        try {
            List<Future<Object>> futuros = new ArrayList<>();
            for (Callable<?> tarea : tareas) {
                futuros.add(pool.submit(() -> {
                    largada.await();
                    try {
                        return tarea.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            largada.countDown();
            List<Object> resultados = new ArrayList<>();
            for (Future<Object> futuro : futuros) {
                resultados.add(futuro.get(30, TimeUnit.SECONDS));
            }
            return resultados;
        } finally {
            pool.shutdownNow();
        }
    }
}
