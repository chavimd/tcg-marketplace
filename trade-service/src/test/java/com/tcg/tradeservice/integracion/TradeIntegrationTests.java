package com.tcg.tradeservice.integracion;

import com.tcg.tradeservice.dto.CreateTradeRequest;
import com.tcg.tradeservice.dto.ItemTradeRequest;
import com.tcg.tradeservice.dto.PropuestaResponse;
import com.tcg.tradeservice.service.TradeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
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
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Trueques contra PostgreSQL real, con el esquema de las migraciones Flyway de
 * auth-service. Prueba la transferencia de stock, el bloqueo FOR UPDATE entre
 * propuestas que compiten por la misma carta y el vencimiento de pendientes.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.flyway.locations=filesystem:../auth-service/src/main/resources/db/migration",
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.trades.expiracion-cron=-"
})
class TradeIntegrationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private TradeService tradeService;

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
    void aceptarTransfiereElStockEnAmbosSentidos() {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long pikachu = carta("Pikachu");
        long charizard = carta("Charizard");
        long pubBob = publicacion(bob, pikachu, 1);
        long pubCarol = publicacion(carol, charizard, 3);

        PropuestaResponse propuesta = tradeService.create(bob, new CreateTradeRequest(
                "carol",
                List.of(new ItemTradeRequest(pubBob, 1)),
                List.of(new ItemTradeRequest(pubCarol, 2))));
        PropuestaResponse aceptada = tradeService.accept(propuesta.id(), carol);

        assertEquals("ACEPTADA", aceptada.estado());
        // La publicación de bob queda en 0 y se oculta (no se borra: hay historial).
        assertEquals(0, stockDe(pubBob));
        assertEquals("OCULTA", estadoDe(pubBob));
        assertEquals(1, stockDeCarta(carol, pikachu));
        assertEquals(1, stockDe(pubCarol));
        assertEquals(2, stockDeCarta(bob, charizard));
    }

    @Test
    void unTruequeConCartasSinPrecioSeAceptaYConservaElPrecioVacio() {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long pikachu = carta("Pikachu");
        long charizard = carta("Charizard");
        long pubBob = publicacionSinPrecio(bob, pikachu, 1);   // solo trueque
        long pubCarol = publicacion(carol, charizard, 2);      // con precio

        PropuestaResponse propuesta = tradeService.create(bob, new CreateTradeRequest(
                "carol",
                List.of(new ItemTradeRequest(pubBob, 1)),
                List.of(new ItemTradeRequest(pubCarol, 1))));
        PropuestaResponse aceptada = tradeService.accept(propuesta.id(), carol);

        assertEquals("ACEPTADA", aceptada.estado());
        assertEquals(0, stockDe(pubBob));
        assertEquals(1, stockDe(pubCarol));
        // Quien recibe la carta sin precio la recibe también sin precio (sigue siendo solo trueque).
        assertEquals(1, stockDeCarta(carol, pikachu));
        assertNull(precioDeCarta(carol, pikachu));
        // La carta con precio conserva su precio al llegar a bob.
        assertEquals(1, stockDeCarta(bob, charizard));
        assertEquals(0, new BigDecimal("10.00").compareTo(precioDeCarta(bob, charizard)));
    }

    @Test
    void dosPropuestasPorLaMismaCartaSoloSeAceptaUna() throws Exception {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long dana = usuario("dana");
        long mewtwo = carta("Mewtwo");
        long pubBob = publicacion(bob, mewtwo, 1);

        PropuestaResponse paraCarol = tradeService.create(bob, new CreateTradeRequest(
                "carol", List.of(new ItemTradeRequest(pubBob, 1)), List.of()));
        PropuestaResponse paraDana = tradeService.create(bob, new CreateTradeRequest(
                "dana", List.of(new ItemTradeRequest(pubBob, 1)), List.of()));

        List<Object> resultados = enParalelo(
                () -> tradeService.accept(paraCarol.id(), carol),
                () -> tradeService.accept(paraDana.id(), dana));

        long aceptadas = resultados.stream().filter(PropuestaResponse.class::isInstance).count();
        long rechazadas = resultados.stream()
                .filter(r -> r instanceof ResponseStatusException e && e.getStatusCode().value() == 409)
                .count();
        assertEquals(1, aceptadas, () -> "Resultados: " + resultados);
        assertEquals(1, rechazadas, () -> "Resultados: " + resultados);
        assertEquals(0, stockDe(pubBob));
        // La carta terminó en exactamente una colección.
        assertEquals(1, stockDeCarta(carol, mewtwo) + stockDeCarta(dana, mewtwo));
    }

    @Test
    void lasPendientesViejasVencenYLasRecientesNo() {
        long bob = usuario("bob");
        usuario("carol");
        long pubBob = publicacion(bob, carta("Eevee"), 2);

        PropuestaResponse vieja = tradeService.create(bob, new CreateTradeRequest(
                "carol", List.of(new ItemTradeRequest(pubBob, 1)), List.of()));
        PropuestaResponse reciente = tradeService.create(bob, new CreateTradeRequest(
                "carol", List.of(new ItemTradeRequest(pubBob, 1)), List.of()));
        jdbc.update("UPDATE propuesta_trade SET created_at = now() - interval '20 days' WHERE id = ?", vieja.id());

        int vencidas = tradeService.expirarPendientes(14);

        assertEquals(1, vencidas);
        assertEquals("EXPIRADA", estadoPropuesta(vieja.id()));
        assertEquals("PENDIENTE", estadoPropuesta(reciente.id()));
        // Vencer no toca stock: una pendiente nunca reservó inventario.
        assertEquals(2, stockDe(pubBob));
    }

    // --- datos de prueba ---

    private long usuario(String username) {
        return jdbc.queryForObject(
                "INSERT INTO usuarios (username, email, password_hash) VALUES (?, ?, 'x') RETURNING id",
                Long.class, username, username + "@test.local");
    }

    private long carta(String nombre) {
        return jdbc.queryForObject("""
                INSERT INTO cartas_catalogo (juego_id, nombre, numero_set, set_nombre, rareza)
                VALUES (?, ?, ?, 'Base Set', 'RARA') RETURNING id
                """, Long.class, juegoId, nombre, nombre.toLowerCase() + "-001");
    }

    private long publicacion(long usuarioId, long cartaId, int stock) {
        return jdbc.queryForObject("""
                INSERT INTO publicacion_inventario
                    (usuario_id, carta_id, tipo_item, precio_unitario, stock, estado_publicacion)
                VALUES (?, ?, 'CARTA', 10.00, ?, 'DISPONIBLE') RETURNING id
                """, Long.class, usuarioId, cartaId, stock);
    }

    private long publicacionSinPrecio(long usuarioId, long cartaId, int stock) {
        return jdbc.queryForObject("""
                INSERT INTO publicacion_inventario
                    (usuario_id, carta_id, tipo_item, precio_unitario, stock, estado_publicacion)
                VALUES (?, ?, 'CARTA', NULL, ?, 'DISPONIBLE') RETURNING id
                """, Long.class, usuarioId, cartaId, stock);
    }

    private BigDecimal precioDeCarta(long usuarioId, long cartaId) {
        return jdbc.queryForObject("""
                SELECT precio_unitario FROM publicacion_inventario
                WHERE usuario_id = ? AND carta_id = ? ORDER BY id LIMIT 1
                """, BigDecimal.class, usuarioId, cartaId);
    }

    private int stockDe(long publicacionId) {
        return jdbc.queryForObject(
                "SELECT stock FROM publicacion_inventario WHERE id = ?", Integer.class, publicacionId);
    }

    private String estadoDe(long publicacionId) {
        return jdbc.queryForObject(
                "SELECT estado_publicacion FROM publicacion_inventario WHERE id = ?", String.class, publicacionId);
    }

    private int stockDeCarta(long usuarioId, long cartaId) {
        return jdbc.queryForObject("""
                SELECT coalesce(sum(stock), 0) FROM publicacion_inventario
                WHERE usuario_id = ? AND carta_id = ?
                """, Integer.class, usuarioId, cartaId);
    }

    private String estadoPropuesta(long propuestaId) {
        return jdbc.queryForObject(
                "SELECT estado FROM propuesta_trade WHERE id = ?", String.class, propuestaId);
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
