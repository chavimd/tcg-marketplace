package com.tcg.catalogservice.controller;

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


@RestController
@RequestMapping("/api")
public class TiendaController {

    private final TiendaService tiendaService;

    public TiendaController(TiendaService tiendaService) {
        this.tiendaService = tiendaService;
    }

    @GetMapping("/cart")
    public CarritoResponse getCart(Authentication authentication) {
        return tiendaService.getCart(requireUserId(authentication));
    }

    @PostMapping("/cart/items")
    public CarritoResponse addItem(Authentication authentication,
                                  @Valid @RequestBody CartItemRequest request) {
        return tiendaService.addItem(requireUserId(authentication), request.productId(), request.cantidad());
    }

    @PatchMapping("/cart/items/{id}")
    public CarritoResponse updateItem(Authentication authentication,
                                     @PathVariable Long id,
                                     @RequestParam int quantity) {
        return tiendaService.updateItem(requireUserId(authentication), id, quantity);
    }

    @DeleteMapping("/cart/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(Authentication authentication, @PathVariable Long id) {
        tiendaService.removeItem(requireUserId(authentication), id);
    }

    @PostMapping("/orders/checkout")
    public ResponseEntity<OrdenResponse> checkout(
            Authentication authentication,
            @Valid @RequestBody CheckoutRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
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

    @GetMapping("/orders/me")
    public Page<OrdenResponse> myOrders(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        validarPagina(page, size);
        return tiendaService.myOrders(requireUserId(authentication), page, size);
    }

    @GetMapping("/orders/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public Page<OrdenResponse> allOrders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        validarPagina(page, size);
        return tiendaService.allOrders(page, size);
    }

    @PatchMapping("/orders/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public OrdenResponse updateStatus(@PathVariable Long id,
                                      @Valid @RequestBody OrderStatusRequest request) {
        return tiendaService.updateOrderStatus(id, request.estado());
    }

    @PatchMapping("/orders/{id}/cancel")
    public OrdenResponse cancelOrder(Authentication authentication, @PathVariable Long id) {
        return tiendaService.cancelOrder(requireUserId(authentication), id);
    }

    @GetMapping("/admin/metrics")
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.Map<String, Object> metrics(@RequestParam(defaultValue = "month") String period) {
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