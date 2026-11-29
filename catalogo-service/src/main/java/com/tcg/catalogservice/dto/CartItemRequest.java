package com.tcg.catalogservice.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CartItemRequest(
        @NotNull(message = "El producto es obligatorio") Long productId,
        @Min(value = 1, message = "La cantidad debe ser mayor que cero") Integer quantity
) {
    public int cantidad() {
        return quantity == null ? 1 : quantity;
    }
}
