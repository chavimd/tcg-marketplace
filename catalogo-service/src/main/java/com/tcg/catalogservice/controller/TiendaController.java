package com.tcg.catalogservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.tcg.catalogservice.config.OpenApiConfig;
import com.tcg.catalogservice.dto.CarritoResponse;
import com.tcg.catalogservice.dto.CartItemRequest;
import com.tcg.catalogservice.dto.CheckoutRequest;
import com.tcg.catalogservice.dto.CheckoutResult;
import com.tcg.catalogservice.dto.OrderStatusRequest;
import com.tcg.catalogservice.dto.OrdenResponse;
import com.tcg.catalogservice.service.TiendaService;
import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;


@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Tienda", description = "Carrito de compras y órdenes de productos sellados.")
@RestController
@RequestMapping("/api")
public class TiendaController {

    private final TiendaService tiendaService;

    public TiendaController(TiendaService tiendaService) {
        this.tiendaService = tiendaService;
    }

    @Operation(
            summary = "Ver mi carrito",
            description = "Devuelve el carrito del usuario autenticado.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Carrito actual"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido")
            })
    @GetMapping("/cart")
    public CarritoResponse getCart(@Parameter(hidden = true) Authentication authentication) {
        return tiendaService.getCart(requireUserId(authentication));
    }

    @Operation(
            summary = "Agregar un producto al carrito",
            description = "Agrega un producto al carrito con la cantidad indicada.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Carrito actualizado"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "Producto no encontrado")
            })
    @PostMapping("/cart/items")
    public CarritoResponse addItem(@Parameter(hidden = true) Authentication authentication,
                                  @Valid @RequestBody CartItemRequest request) {
        return tiendaService.addItem(requireUserId(authentication), request.productId(), request.cantidad());
    }

    @Operation(
            summary = "Cambiar la cantidad de un ítem",
            description = "Cambia la cantidad de un ítem del carrito.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Carrito actualizado"),
                    @ApiResponse(responseCode = "400", description = "Cantidad inválida (debe ser mayor que cero)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "Ítem no encontrado")
            })
    @PatchMapping("/cart/items/{id}")
    public CarritoResponse updateItem(@Parameter(hidden = true) Authentication authentication,
                                     @PathVariable Long id,
                                     @Parameter(description = "Nueva cantidad del ítem") @RequestParam int quantity) {
        return tiendaService.updateItem(requireUserId(authentication), id, quantity);
    }

    @Operation(
            summary = "Quitar un ítem del carrito",
            description = "Elimina un ítem del carrito.",
            responses = {
                    @ApiResponse(responseCode = "204", description = "Ítem eliminado"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "Ítem no encontrado")
            })
    @DeleteMapping("/cart/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@Parameter(hidden = true) Authentication authentication, @PathVariable Long id) {
        tiendaService.removeItem(requireUserId(authentication), id);
    }

    @Operation(
            summary = "Confirmar la compra",
            description = "Convierte el carrito en una orden. Con el header Idempotency-Key, reintentar no duplica la orden.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ya existía una orden con esa Idempotency-Key; se devuelve la misma"),
                    @ApiResponse(responseCode = "201", description = "Orden creada"),
                    @ApiResponse(responseCode = "400", description = "Datos inválidos o Idempotency-Key demasiado larga (máximo 80 caracteres)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "409", description = "La orden se está procesando; reintenta en unos segundos")
            })
    @PostMapping("/orders/checkout")
    public ResponseEntity<OrdenResponse> checkout(
            @Parameter(hidden = true) Authentication authentication,
            @Valid @RequestBody CheckoutRequest request,
            @Parameter(description = "Clave opcional: si se reintenta el checkout con la misma clave no se duplica la orden") @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        Long userId = requireUserId(authentication);
        try {
            CheckoutResult resultado = tiendaService.checkout(userId, request, idempotencyKey);
            return ResponseEntity.status(resultado.creado() ? HttpStatus.CREATED : HttpStatus.OK)
                    .body(resultado.orden());
        } catch (DataIntegrityViolationException e) {
            if (idempotencyKey == null || idempotencyKey.isBlank()) {
                throw e;
            }
            // Dos checkouts simultáneos con la misma clave: devolvemos la orden ganadora.
            return ResponseEntity.ok(tiendaService.buscarCheckout(userId, idempotencyKey));
        }
    }

    @Operation(
            summary = "Ver mis órdenes",
            description = "Lista paginada de las órdenes del usuario autenticado.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Página de órdenes"),
                    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos (página >= 0, tamaño entre 1 y 100)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido")
            })
    @GetMapping("/orders/me")
    public Page<OrdenResponse> myOrders(
            @Parameter(hidden = true) Authentication authentication,
            @Parameter(description = "Número de página, empezando en 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Tamaño de página (entre 1 y 100)") @RequestParam(defaultValue = "10") int size) {
        validarPagina(page, size);
        return tiendaService.myOrders(requireUserId(authentication), page, size);
    }

    @Operation(
            summary = "Listar todas las órdenes",
            description = "Solo ADMIN. Lista paginada de las órdenes de todos los usuarios.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Página de órdenes"),
                    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos (página >= 0, tamaño entre 1 y 100)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN")
            })
    @GetMapping("/orders/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public Page<OrdenResponse> allOrders(
            @Parameter(description = "Número de página, empezando en 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Tamaño de página (entre 1 y 100)") @RequestParam(defaultValue = "20") int size) {
        validarPagina(page, size);
        return tiendaService.allOrders(page, size);
    }

    @Operation(
            summary = "Cambiar el estado de una orden",
            description = "Solo ADMIN. Actualiza el estado de una orden.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Estado actualizado"),
                    @ApiResponse(responseCode = "400", description = "Estado inválido"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "404", description = "Orden no encontrada"),
                    @ApiResponse(responseCode = "409", description = "Cambio de estado no permitido")
            })
    @PatchMapping("/orders/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public OrdenResponse updateStatus(@PathVariable Long id,
                                      @Valid @RequestBody OrderStatusRequest request) {
        return tiendaService.updateOrderStatus(id, request.estado());
    }

    @Operation(
            summary = "Cancelar una orden",
            description = "Cancela una orden propia; solo se pueden cancelar las órdenes pendientes.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Orden cancelada"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "No puedes cancelar esta orden"),
                    @ApiResponse(responseCode = "404", description = "Orden no encontrada"),
                    @ApiResponse(responseCode = "409", description = "Solo se pueden cancelar órdenes pendientes")
            })
    @PatchMapping("/orders/{id}/cancel")
    public OrdenResponse cancelOrder(@Parameter(hidden = true) Authentication authentication, @PathVariable Long id) {
        return tiendaService.cancelOrder(requireUserId(authentication), id);
    }

    @Operation(
            summary = "Ver métricas de ventas",
            description = "Solo ADMIN. Devuelve métricas del periodo indicado.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Métricas calculadas"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN")
            })
    @GetMapping("/admin/metrics")
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.Map<String, Object> metrics(@Parameter(description = "Periodo de las métricas (por defecto: month)") @RequestParam(defaultValue = "month") String period) {
        return tiendaService.getMetrics(period);
    }

    private static void validarPagina(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La página debe ser >= 0 y el tamaño debe estar entre 1 y 100");
        }
    }

    private Long requireUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "No autenticado");
        }
        Object details = authentication.getDetails();
        if (details instanceof Long userId) {
            return userId;
        }
        throw new ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED, "Token sin identificador de usuario");
    }
}