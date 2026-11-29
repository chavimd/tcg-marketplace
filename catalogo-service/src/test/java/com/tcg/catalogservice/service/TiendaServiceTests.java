package com.tcg.catalogservice.service;

import com.tcg.catalogservice.dto.CheckoutRequest;
import com.tcg.catalogservice.dto.OrdenResponse;
import com.tcg.catalogservice.model.Carrito;
import com.tcg.catalogservice.model.CarritoItem;
import com.tcg.catalogservice.model.DetalleOrden;
import com.tcg.catalogservice.model.Orden;
import com.tcg.catalogservice.model.ProductoSelladoCatalogo;
import com.tcg.catalogservice.model.UsuarioRef;
import com.tcg.catalogservice.repository.CarritoItemRepository;
import com.tcg.catalogservice.repository.CarritoRepository;
import com.tcg.catalogservice.repository.DetalleOrdenRepository;
import com.tcg.catalogservice.repository.OrdenRepository;
import com.tcg.catalogservice.repository.ProductoSelladoRepository;
import com.tcg.catalogservice.repository.UsuarioRefRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TiendaServiceTests {

    private final CarritoRepository carritoRepository = mock(CarritoRepository.class);
    private final CarritoItemRepository carritoItemRepository = mock(CarritoItemRepository.class);
    private final ProductoSelladoRepository productoRepository = mock(ProductoSelladoRepository.class);
    private final OrdenRepository ordenRepository = mock(OrdenRepository.class);
    private final DetalleOrdenRepository detalleOrdenRepository = mock(DetalleOrdenRepository.class);
    private final UsuarioRefRepository usuarioRepository = mock(UsuarioRefRepository.class);

    private final TiendaService service = new TiendaService(
            carritoRepository, carritoItemRepository, productoRepository,
            ordenRepository, detalleOrdenRepository, usuarioRepository);

    @Test
    void marcaOrdenPendienteComoPagada() {
        Orden orden = new Orden(null, new BigDecimal("360.00"));
        when(ordenRepository.findById(1L)).thenReturn(Optional.of(orden));
        when(detalleOrdenRepository.findAllByOrden(orden)).thenReturn(List.of());
        when(ordenRepository.save(any(Orden.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.updateOrderStatus(1L, "pagada");

        assertEquals("PAGADA", orden.getEstado());
        assertEquals("PAGADA", response.estado());
    }

    @Test
    void cancelarDevuelveStockAlProducto() {
        Orden orden = new Orden(null, new BigDecimal("360.00"));
        ProductoSelladoCatalogo producto = mock(ProductoSelladoCatalogo.class);
        when(producto.getId()).thenReturn(9L);
        when(producto.getStock()).thenReturn(38);
        DetalleOrden detalle = new DetalleOrden(orden, producto, 2, new BigDecimal("180.00"), "Booster");

        when(ordenRepository.findById(1L)).thenReturn(Optional.of(orden));
        when(detalleOrdenRepository.findAllByOrden(orden)).thenReturn(List.of(detalle));
        when(productoRepository.findByIdForUpdate(9L)).thenReturn(Optional.of(producto));
        when(ordenRepository.save(any(Orden.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.updateOrderStatus(1L, "CANCELADA");

        assertEquals("CANCELADA", orden.getEstado());
        verify(producto).setStock(40);
        verify(productoRepository).save(producto);
    }

    @Test
    void noPermiteCancelarUnaOrdenEnviada() {
        Orden orden = new Orden(null, new BigDecimal("180.00"));
        orden.setEstado("ENVIADA");
        when(ordenRepository.findById(1L)).thenReturn(Optional.of(orden));
        when(detalleOrdenRepository.findAllByOrden(orden)).thenReturn(List.of());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.updateOrderStatus(1L, "CANCELADA"));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals("ENVIADA", orden.getEstado());
    }

    @Test
    void rechazaEstadoDesconocido() {
        Orden orden = new Orden(null, new BigDecimal("180.00"));
        when(ordenRepository.findById(1L)).thenReturn(Optional.of(orden));
        when(detalleOrdenRepository.findAllByOrden(orden)).thenReturn(List.of());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.updateOrderStatus(1L, "PERDIDA"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void elClienteCancelaSuPropiaOrdenPendiente() {
        UsuarioRef comprador = mock(UsuarioRef.class);
        when(comprador.getId()).thenReturn(7L);
        Orden orden = new Orden(comprador, new BigDecimal("180.00"));

        when(ordenRepository.findById(1L)).thenReturn(Optional.of(orden));
        when(detalleOrdenRepository.findAllByOrden(orden)).thenReturn(List.of());
        when(ordenRepository.save(any(Orden.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.cancelOrder(7L, 1L);

        assertEquals("CANCELADA", response.estado());
        assertEquals("CANCELADA", orden.getEstado());
    }

    @Test
    void noPermiteCancelarUnaOrdenAjena() {
        UsuarioRef comprador = mock(UsuarioRef.class);
        when(comprador.getId()).thenReturn(9L);
        Orden orden = new Orden(comprador, new BigDecimal("180.00"));
        when(ordenRepository.findById(1L)).thenReturn(Optional.of(orden));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.cancelOrder(7L, 1L));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    @Test
    void noPermiteCancelarUnaOrdenYaPagadaDesdeElCliente() {
        UsuarioRef comprador = mock(UsuarioRef.class);
        when(comprador.getId()).thenReturn(7L);
        Orden orden = new Orden(comprador, new BigDecimal("180.00"));
        orden.setEstado("PAGADA");
        when(ordenRepository.findById(1L)).thenReturn(Optional.of(orden));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.cancelOrder(7L, 1L));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void checkoutSinCarritoFalla() {
        when(carritoRepository.findByUsuario_Id(7L)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.checkout(7L, new CheckoutRequest("QR_BOLIVIA", "Calle 1", null)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void checkoutExigeDireccionDeEnvio() {
        Carrito carrito = mock(Carrito.class);
        CarritoItem item = mock(CarritoItem.class);
        ProductoSelladoCatalogo producto = mock(ProductoSelladoCatalogo.class);
        when(producto.getId()).thenReturn(3L);
        when(producto.getActivo()).thenReturn(true);
        when(producto.getStock()).thenReturn(5);
        when(producto.getPrecioReferencia()).thenReturn(new BigDecimal("100.00"));
        when(item.getProducto()).thenReturn(producto);
        when(item.getCantidad()).thenReturn(1);
        when(carritoRepository.findByUsuario_Id(7L)).thenReturn(Optional.of(carrito));
        when(carritoItemRepository.findAllByCarrito(carrito)).thenReturn(List.of(item));
        when(productoRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(producto));
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(mock(UsuarioRef.class)));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> service.checkout(7L, new CheckoutRequest("QR_BOLIVIA", "   ", null)));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void checkoutRepetidoDevuelveLaOrdenExistenteSinTocarElCarrito() {
        Orden existente = new Orden(null, new BigDecimal("180.00"));
        when(ordenRepository.findByComprador_IdAndIdempotencyKey(7L, "clave-1"))
                .thenReturn(Optional.of(existente));
        when(detalleOrdenRepository.findAllByOrden(existente)).thenReturn(List.of());

        var resultado = service.checkout(7L,
                new CheckoutRequest("QR_BOLIVIA", "Calle 1", null), "clave-1");

        assertFalse(resultado.creado());
        assertEquals(new BigDecimal("180.00"), resultado.orden().total());
        verifyNoInteractions(carritoRepository);
    }

    @Test
    void checkoutGuardaLaClaveDeIdempotencia() {
        Carrito carrito = mock(Carrito.class);
        CarritoItem item = mock(CarritoItem.class);
        ProductoSelladoCatalogo producto = mock(ProductoSelladoCatalogo.class);
        when(producto.getId()).thenReturn(3L);
        when(producto.getNombre()).thenReturn("Booster");
        when(producto.getActivo()).thenReturn(true);
        when(producto.getStock()).thenReturn(5);
        when(producto.getPrecioReferencia()).thenReturn(new BigDecimal("100.00"));
        when(item.getProducto()).thenReturn(producto);
        when(item.getCantidad()).thenReturn(1);
        when(carritoRepository.findByUsuario_Id(7L)).thenReturn(Optional.of(carrito));
        when(carritoItemRepository.findAllByCarrito(carrito)).thenReturn(List.of(item));
        when(productoRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(producto));
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(mock(UsuarioRef.class)));
        when(ordenRepository.saveAndFlush(any(Orden.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(detalleOrdenRepository.findAllByOrden(any(Orden.class))).thenReturn(List.of());

        var resultado = service.checkout(7L,
                new CheckoutRequest("TRANSFERENCIA", "Calle 1", "tocar timbre"), "clave-2");

        assertTrue(resultado.creado());
        assertEquals("TRANSFERENCIA", resultado.orden().metodoPago());
        verify(ordenRepository).saveAndFlush(argThat(orden ->
                "clave-2".equals(orden.getIdempotencyKey())
                        && "Calle 1".equals(orden.getDireccionEnvio())));
    }

    @Test
    void unaClaveEnBlancoNoSeGuarda() {
        Carrito carrito = mock(Carrito.class);
        CarritoItem item = mock(CarritoItem.class);
        ProductoSelladoCatalogo producto = mock(ProductoSelladoCatalogo.class);
        when(producto.getId()).thenReturn(3L);
        when(producto.getNombre()).thenReturn("Booster");
        when(producto.getActivo()).thenReturn(true);
        when(producto.getStock()).thenReturn(5);
        when(producto.getPrecioReferencia()).thenReturn(new BigDecimal("100.00"));
        when(item.getProducto()).thenReturn(producto);
        when(item.getCantidad()).thenReturn(1);
        when(carritoRepository.findByUsuario_Id(7L)).thenReturn(Optional.of(carrito));
        when(carritoItemRepository.findAllByCarrito(carrito)).thenReturn(List.of(item));
        when(productoRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(producto));
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(mock(UsuarioRef.class)));
        when(ordenRepository.saveAndFlush(any(Orden.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(detalleOrdenRepository.findAllByOrden(any(Orden.class))).thenReturn(List.of());

        service.checkout(7L, new CheckoutRequest("QR_BOLIVIA", "Calle 1", null), "   ");

        verify(ordenRepository).saveAndFlush(argThat(orden -> orden.getIdempotencyKey() == null));
    }

    @Test
    void misPedidosSeConsultanPaginadosPorComprador() {
        Orden orden = new Orden(null, new BigDecimal("120.00"));
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(mock(UsuarioRef.class)));
        when(ordenRepository.findByCompradorPaged(7L, PageRequest.of(1, 10)))
                .thenReturn(new PageImpl<>(List.of(orden), PageRequest.of(1, 10), 11));
        when(detalleOrdenRepository.findAllByOrden(orden)).thenReturn(List.of());

        Page<OrdenResponse> pagina = service.myOrders(7L, 1, 10);

        assertEquals(1, pagina.getContent().size());
        assertEquals(11, pagina.getTotalElements());
        assertEquals(2, pagina.getTotalPages());
    }

    @Test
    void misPedidosDeUnUsuarioInexistenteDan404() {
        when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.myOrders(99L, 0, 10));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verifyNoInteractions(ordenRepository);
    }
}
