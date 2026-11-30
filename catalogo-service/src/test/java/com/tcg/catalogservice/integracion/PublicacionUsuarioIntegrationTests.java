package com.tcg.catalogservice.integracion;

import com.tcg.catalogservice.dto.PrecioPublicacionRequest;
import com.tcg.catalogservice.dto.PublicacionResponse;
import com.tcg.catalogservice.dto.PublicarCartaRequest;
import com.tcg.catalogservice.service.CatalogoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Publicar una carta propia contra PostgreSQL real (migraciones de auth-service, incluida la
 * V9 que vuelve opcional el precio). Cubre lo que un mock no ve: que la columna acepte NULL,
 * que Hibernate valide el esquema y que la consulta del catálogo muestre las cartas sin precio.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.flyway.locations=filesystem:../auth-service/src/main/resources/db/migration",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class PublicacionUsuarioIntegrationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private CatalogoService catalogoService;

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
    void publicarSinPrecioDejaLaCartaSoloParaTruequeYApareceEnElCatalogo() {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long pikachu = carta("Pikachu");

        PublicacionResponse publicada = catalogoService.publishMyCard(
                bob, new PublicarCartaRequest(pikachu, null, null, null));

        assertNull(publicada.precioUnitario());
        assertEquals(1, publicada.stock());
        assertEquals("Mint", publicada.estadoConservacion());
        assertEquals("DISPONIBLE", publicada.estadoPublicacion());
        assertEquals("bob", publicada.username());
        // Otro usuario la ve en el catálogo; el dueño no (se excluye a sí mismo).
        var paraCarol = catalogoService.searchAvailable(carol, "", "", "", PageRequest.of(0, 20));
        assertEquals(1, paraCarol.getTotalElements());
        assertNull(paraCarol.getContent().get(0).precioUnitario());
        assertEquals(0, catalogoService.searchAvailable(bob, "", "", "", PageRequest.of(0, 20)).getTotalElements());
    }

    @Test
    void publicarConPrecioYEstadoLoGuarda() {
        long bob = usuario("bob");
        long pikachu = carta("Pikachu");

        PublicacionResponse publicada = catalogoService.publishMyCard(
                bob, new PublicarCartaRequest(pikachu, 2, new BigDecimal("150.00"), "Near Mint"));

        assertEquals(0, new BigDecimal("150.00").compareTo(publicada.precioUnitario()));
        assertEquals(2, publicada.stock());
        assertEquals("Near Mint", publicada.estadoConservacion());
    }

    @Test
    void publicarDeNuevoLaMismaCartaSumaUnidadesYConservaElPrecio() {
        long bob = usuario("bob");
        long pikachu = carta("Pikachu");
        catalogoService.publishMyCard(bob, new PublicarCartaRequest(pikachu, 1, new BigDecimal("80.00"), "Mint"));

        PublicacionResponse segunda = catalogoService.publishMyCard(
                bob, new PublicarCartaRequest(pikachu, 2, null, "mint"));

        assertEquals(3, segunda.stock());
        assertEquals(0, new BigDecimal("80.00").compareTo(segunda.precioUnitario()));
        assertEquals(1, filas(bob));
    }

    @Test
    void publicarDeNuevoReactivaUnaPublicacionOculta() {
        long bob = usuario("bob");
        long pikachu = carta("Pikachu");
        PublicacionResponse inicial = catalogoService.publishMyCard(
                bob, new PublicarCartaRequest(pikachu, 1, null, null));
        jdbc.update("UPDATE publicacion_inventario SET estado_publicacion = 'OCULTA' WHERE id = ?", inicial.id());

        PublicacionResponse reactivada = catalogoService.publishMyCard(
                bob, new PublicarCartaRequest(pikachu, 1, null, null));

        assertEquals("DISPONIBLE", reactivada.estadoPublicacion());
        assertEquals(2, reactivada.stock());
    }

    @Test
    void conOtroEstadoDeConservacionNoMezclaLasUnidades() {
        long bob = usuario("bob");
        long pikachu = carta("Pikachu");
        catalogoService.publishMyCard(bob, new PublicarCartaRequest(pikachu, 1, null, "Mint"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> catalogoService.publishMyCard(bob, new PublicarCartaRequest(pikachu, 1, null, "Played")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(1, filas(bob));
    }

    @Test
    void unaCartaQueNoExisteEnElCatalogoDaNotFound() {
        long bob = usuario("bob");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> catalogoService.publishMyCard(bob, new PublicarCartaRequest(9999L, 1, null, null)));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void cadaUsuarioTieneSuPropiaPublicacionDeLaMismaCarta() {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long pikachu = carta("Pikachu");

        PublicacionResponse deBob = catalogoService.publishMyCard(bob, new PublicarCartaRequest(pikachu, 1, null, null));
        PublicacionResponse deCarol = catalogoService.publishMyCard(carol, new PublicarCartaRequest(pikachu, 1, null, null));

        assertNotEquals(deBob.id(), deCarol.id());
    }

    @Test
    void elPrecioSePuedePonerCambiarYQuitar() {
        long bob = usuario("bob");
        long pikachu = carta("Pikachu");
        PublicacionResponse publicada = catalogoService.publishMyCard(
                bob, new PublicarCartaRequest(pikachu, 1, null, null));

        PublicacionResponse conPrecio = catalogoService.updatePrice(
                bob, publicada.id(), new PrecioPublicacionRequest(new BigDecimal("99.50")));
        assertEquals(0, new BigDecimal("99.50").compareTo(conPrecio.precioUnitario()));

        PublicacionResponse sinPrecio = catalogoService.updatePrice(
                bob, publicada.id(), new PrecioPublicacionRequest(null));
        assertNull(sinPrecio.precioUnitario());
        assertTrue(precioEnBase(publicada.id()) == null);
    }

    @Test
    void nadieMasPuedeCambiarElPrecioDeUnaPublicacionAjena() {
        long bob = usuario("bob");
        long carol = usuario("carol");
        long pikachu = carta("Pikachu");
        PublicacionResponse deBob = catalogoService.publishMyCard(
                bob, new PublicarCartaRequest(pikachu, 1, new BigDecimal("10.00"), null));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> catalogoService.updatePrice(carol, deBob.id(), new PrecioPublicacionRequest(null)));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertEquals(0, new BigDecimal("10.00").compareTo(precioEnBase(deBob.id())));
    }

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

    private int filas(long usuarioId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM publicacion_inventario WHERE usuario_id = ?", Integer.class, usuarioId);
    }

    private BigDecimal precioEnBase(long publicacionId) {
        return jdbc.queryForObject(
                "SELECT precio_unitario FROM publicacion_inventario WHERE id = ?", BigDecimal.class, publicacionId);
    }
}
