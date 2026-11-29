package com.tcg.catalogservice.service;

import com.tcg.catalogservice.dto.CarritoItemResponse;
import com.tcg.catalogservice.dto.CarritoResponse;
import com.tcg.catalogservice.dto.CheckoutRequest;
import com.tcg.catalogservice.dto.CheckoutResult;
import com.tcg.catalogservice.dto.DetalleOrdenResponse;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class TiendaService {

    private static final Map<String, Set<String>> TRANSICIONES = Map.of(
            "PENDIENTE", Set.of("PAGADA", "CANCELADA"),
            "PAGADA", Set.of("ENVIADA", "CANCELADA"),
            "ENVIADA", Set.of(),
            "CANCELADA", Set.of());
    private static final Set<String> ESTADOS_VALIDOS = Set.of("PAGADA", "ENVIADA", "CANCELADA");
    private static final Set<String> METODOS_PAGO = Set.of("QR_BOLIVIA", "TRANSFERENCIA", "CONTRAENTREGA");

    private final CarritoRepository carritoRepository;
    private final CarritoItemRepository carritoItemRepository;
    private final ProductoSelladoRepository productoRepository;
    private final OrdenRepository ordenRepository;
    private final DetalleOrdenRepository detalleOrdenRepository;
    private final UsuarioRefRepository usuarioRepository;

    public TiendaService(
            CarritoRepository carritoRepository,
            CarritoItemRepository carritoItemRepository,
            ProductoSelladoRepository productoRepository,
            OrdenRepository ordenRepository,
            DetalleOrdenRepository detalleOrdenRepository,
            UsuarioRefRepository usuarioRepository) {
        this.carritoRepository = carritoRepository;
        this.carritoItemRepository = carritoItemRepository;
        this.productoRepository = productoRepository;
        this.ordenRepository = ordenRepository;
        this.detalleOrdenRepository = detalleOrdenRepository;
        this.usuarioRepository = usuarioRepository;
    }

    private UsuarioRef findUser(Long userId) {
        return usuarioRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
    }

    private Carrito getOrCreateCarrito(Long userId) {
        UsuarioRef usuario = findUser(userId);
        return carritoRepository.findByUsuario(usuario).orElseGet(() -> carritoRepository.save(new Carrito(usuario)));
    }

    @Transactional(readOnly = true)
    public CarritoResponse getCart(Long userId) {
        Carrito carrito = carritoRepository.findByUsuario_Id(userId).orElse(null);
        if (carrito == null) {
            return new CarritoResponse(null, List.of(), BigDecimal.ZERO, 0);
        }
        List<CarritoItemResponse> items = carritoItemRepository.findAllByCarrito(carrito).stream()
                .map(this::toItemResponse)
                .toList();
        BigDecimal total = items.stream()
                .map(CarritoItemResponse::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int count = items.stream().mapToInt(CarritoItemResponse::cantidad).sum();
        return new CarritoResponse(carrito.getId(), items, total, count);
    }

    @Transactional
    public CarritoResponse addItem(Long userId, Long productoId, int cantidad) {
        if (cantidad < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad debe ser mayor que cero");
        }
        ProductoSelladoCatalogo producto = productoRepository.findById(productoId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto no encontrado"));
        if (!Boolean.TRUE.equals(producto.getActivo())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Producto no disponible");
        }
        if (producto.getStock() < cantidad) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock insuficiente");
        }
        Carrito carrito = getOrCreateCarrito(userId);
        CarritoItem item = carritoItemRepository.findByCarritoAndProducto(carrito, producto).orElse(null);
        if (item == null) {
            item = new CarritoItem(carrito, producto, cantidad);
            carritoItemRepository.save(item);
        } else {
            int nueva = item.getCantidad() + cantidad;
            if (nueva > producto.getStock()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock insuficiente");
            }
            item.setCantidad(nueva);
            carritoItemRepository.save(item);
        }
        return getCart(userId);
    }

    @Transactional
    public CarritoResponse updateItem(Long userId, Long itemId, int cantidad) {
        CarritoItem item = carritoItemRepository.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item no encontrado"));
        if (!item.getCarrito().getUsuario().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes modificar este carrito");
        }
        if (cantidad <= 0) {
            carritoItemRepository.delete(item);
            return getCart(userId);
        }
        if (cantidad > item.getProducto().getStock()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock insuficiente");
        }
        item.setCantidad(cantidad);
        carritoItemRepository.save(item);
        return getCart(userId);
    }

    @Transactional
    public CarritoResponse removeItem(Long userId, Long itemId) {
        CarritoItem item = carritoItemRepository.findById(itemId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item no encontrado"));
        if (!item.getCarrito().getUsuario().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes modificar este carrito");
        }
        carritoItemRepository.delete(item);
        return getCart(userId);
    }

    /**
     * Punto de entrada sin clave de idempotencia (tests y clientes anteriores).
     */
    @Transactional
    public OrdenResponse checkout(Long userId, CheckoutRequest request) {
        return checkout(userId, request, null).orden();
    }

    /**
     * Checkout idempotente. Si el cliente repite la misma Idempotency-Key
     * (doble clic o reintento de red), devuelve la orden ya creada sin volver
     * a descontar stock.
     */
    @Transactional
    public CheckoutResult checkout(Long userId, CheckoutRequest request, String idempotencyKey) {
        String clave = normalizarClave(idempotencyKey);
        if (clave != null) {
            var previa = ordenRepository.findByComprador_IdAndIdempotencyKey(userId, clave);
            if (previa.isPresent()) {
                return new CheckoutResult(
                        toOrdenResponse(previa.get(), detalleOrdenRepository.findAllByOrden(previa.get())),
                        false);
            }
        }
        Carrito carrito = carritoRepository.findByUsuario_Id(userId).orElse(null);
        if (carrito == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El carrito está vacío");
        }
        List<CarritoItem> items = carritoItemRepository.findAllByCarrito(carrito);
        if (items.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El carrito está vacío");
        }
        // Bloquea cada producto para que dos checkouts simultáneos no vendan el mismo stock.
        Map<Long, ProductoSelladoCatalogo> bloqueados = new HashMap<>();
        for (CarritoItem ci : items) {
            Long productoId = ci.getProducto().getId();
            ProductoSelladoCatalogo p = bloqueados.computeIfAbsent(productoId, id -> productoRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Producto no encontrado")));
            if (!Boolean.TRUE.equals(p.getActivo())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Producto no disponible: " + p.getNombre());
            }
            if (ci.getCantidad() > p.getStock()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock insuficiente para " + p.getNombre());
            }
        }
        UsuarioRef comprador = findUser(userId);
        BigDecimal total = items.stream()
                .map(ci -> bloqueados.get(ci.getProducto().getId()).getPrecioReferencia()
                        .multiply(BigDecimal.valueOf(ci.getCantidad())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Total inválido");
        }
        Orden orden = new Orden(comprador, total);
        String metodoPago = request.metodoPago() == null || request.metodoPago().isBlank()
                ? "QR_BOLIVIA"
                : request.metodoPago().trim().toUpperCase();
        if (!METODOS_PAGO.contains(metodoPago)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Método de pago inválido");
        }
        String direccion = request.direccionEnvio() == null ? "" : request.direccionEnvio().trim();
        if (direccion.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La dirección de envío es obligatoria");
        }
        if (direccion.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La dirección no puede superar 255 caracteres");
        }
        orden.setMetodoPago(metodoPago);
        orden.setDireccionEnvio(direccion);
        orden.setNotas(request.notas() == null || request.notas().isBlank() ? null : request.notas().trim());
        orden.setIdempotencyKey(clave);
        // saveAndFlush fuerza el índice único ahora: si dos checkouts simultáneos
        // traen la misma clave, el segundo falla y el controller devuelve la orden ganadora.
        orden = ordenRepository.saveAndFlush(orden);
        for (CarritoItem ci : items) {
            ProductoSelladoCatalogo p = bloqueados.get(ci.getProducto().getId());
            p.setStock(p.getStock() - ci.getCantidad());
            productoRepository.save(p);
            DetalleOrden detalle = new DetalleOrden(
                    orden, p, ci.getCantidad(), p.getPrecioReferencia(), p.getNombre());
            detalleOrdenRepository.save(detalle);
        }
        // clear cart
        carritoItemRepository.deleteAll(items);
        return new CheckoutResult(
                toOrdenResponse(orden, detalleOrdenRepository.findAllByOrden(orden)), true);
    }

    /**
     * Espera brevemente a la transacción ganadora de un checkout concurrente con la
     * misma clave y devuelve su orden. Si no aparece, responde 409 para que el
     * cliente reintente con la misma clave.
     */
    @Transactional(readOnly = true)
    public OrdenResponse buscarCheckout(Long userId, String idempotencyKey) {
        String clave = normalizarClave(idempotencyKey);
        if (clave != null) {
            for (int intento = 0; intento < 10; intento++) {
                var orden = ordenRepository.findByComprador_IdAndIdempotencyKey(userId, clave);
                if (orden.isPresent()) {
                    return toOrdenResponse(orden.get(), detalleOrdenRepository.findAllByOrden(orden.get()));
                }
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El pedido se está procesando. Probá de nuevo en unos segundos.");
    }

    private String normalizarClave(String idempotencyKey) {
        if (idempotencyKey == null) {
            return null;
        }
        String clave = idempotencyKey.trim();
        if (clave.isEmpty()) {
            return null;
        }
        if (clave.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key no puede superar 80 caracteres");
        }
        return clave;
    }

    @Transactional
    public OrdenResponse updateOrderStatus(Long ordenId, String nuevoEstado) {
        Orden orden = ordenRepository.findById(ordenId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada"));
        String estado = nuevoEstado == null ? "" : nuevoEstado.trim().toUpperCase();
        if (!ESTADOS_VALIDOS.contains(estado)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido: " + nuevoEstado);
        }
        String actual = orden.getEstado();
        List<DetalleOrden> detalles = detalleOrdenRepository.findAllByOrden(orden);
        if (estado.equals(actual)) {
            return toOrdenResponse(orden, detalles);
        }
        if (!TRANSICIONES.getOrDefault(actual, Set.of()).contains(estado)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede pasar de " + actual + " a " + estado);
        }
        if ("CANCELADA".equals(estado)) {
            for (DetalleOrden detalle : detalles) {
                if (detalle.getProducto() == null) {
                    continue;
                }
                productoRepository.findByIdForUpdate(detalle.getProducto().getId()).ifPresent(p -> {
                    p.setStock(p.getStock() + detalle.getCantidad());
                    productoRepository.save(p);
                });
            }
        }
        orden.setEstado(estado);
        ordenRepository.save(orden);
        return toOrdenResponse(orden, detalles);
    }

    @Transactional
    public OrdenResponse cancelOrder(Long userId, Long ordenId) {
        Orden orden = ordenRepository.findById(ordenId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada"));
        if (orden.getComprador() == null || !orden.getComprador().getId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes cancelar esta orden");
        }
        if (!"PENDIENTE".equals(orden.getEstado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Solo se pueden cancelar órdenes pendientes");
        }
        return updateOrderStatus(ordenId, "CANCELADA");
    }

    @Transactional(readOnly = true)
    public Page<OrdenResponse> allOrders(int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        return ordenRepository.findAllPaged(pageable)
                .map(o -> toOrdenResponse(o, detalleOrdenRepository.findAllByOrden(o)));
    }

    @Transactional(readOnly = true)
    public List<OrdenResponse> myOrders(Long userId) {
        UsuarioRef usuario = findUser(userId);
        return ordenRepository.findAllByCompradorOrderByCreatedAtDesc(usuario).stream()
                .map(o -> toOrdenResponse(o, detalleOrdenRepository.findAllByOrden(o)))
                .toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getMetrics(String period) {
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime from = switch (period == null ? "month" : period.toLowerCase()) {
            case "day" -> now.minusDays(1);
            case "week" -> now.minusWeeks(1);
            default -> now.minusMonths(1);
        };
        List<Orden> ordenes = ordenRepository.findAll().stream()
                .filter(o -> o.getCreatedAt() != null && !o.getCreatedAt().isBefore(from))
                .filter(o -> !"CANCELADA".equals(o.getEstado()))
                .toList();
        BigDecimal revenue = ordenes.stream().map(Orden::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        long orders = ordenes.size();
        // top products by quantity
        Map<String, Long> top = new java.util.LinkedHashMap<>();
        for (Orden o : ordenes) {
            for (DetalleOrden d : detalleOrdenRepository.findAllByOrden(o)) {
                top.merge(d.getNombreSnapshot(), (long) d.getCantidad(), Long::sum);
            }
        }
        List<Map<String, Object>> topList = new java.util.ArrayList<>();
        top.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(5)
                .forEach(e -> {
                    Map<String, Object> m = new java.util.HashMap<>();
                    m.put("name", e.getKey());
                    m.put("value", e.getValue());
                    topList.add(m);
                });
        return Map.of(
                "period", period == null ? "month" : period,
                "orders", orders,
                "revenue", revenue,
                "topProducts", topList
        );
    }

    private CarritoItemResponse toItemResponse(CarritoItem ci) {
        BigDecimal precio = ci.getProducto().getPrecioReferencia();
        return new CarritoItemResponse(
                ci.getId(),
                ci.getProducto().getId(),
                ci.getProducto().getNombre(),
                ci.getProducto().getImagenUrl(),
                precio,
                ci.getCantidad(),
                precio.multiply(BigDecimal.valueOf(ci.getCantidad()))
        );
    }

    private OrdenResponse toOrdenResponse(Orden orden, List<DetalleOrden> detallesList) {
        List<DetalleOrdenResponse> detalles = detallesList.stream().map(d -> new DetalleOrdenResponse(
                d.getId(),
                d.getProducto() == null ? null : d.getProducto().getId(),
                d.getNombreSnapshot(),
                d.getCantidad(),
                d.getPrecioUnitario(),
                d.getPrecioUnitario().multiply(BigDecimal.valueOf(d.getCantidad()))
        )).toList();
        return new OrdenResponse(
                orden.getId(),
                orden.getTotal(),
                orden.getEstado(),
                orden.getMetodoPago(),
                orden.getDireccionEnvio(),
                orden.getNotas(),
                orden.getCreatedAt(),
                orden.getComprador() == null ? null : orden.getComprador().getUsername(),
                detalles);
    }
}