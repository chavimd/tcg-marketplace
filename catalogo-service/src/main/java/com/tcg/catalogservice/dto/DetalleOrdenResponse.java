package com.tcg.catalogservice.dto;

import java.math.BigDecimal;

public record DetalleOrdenResponse(
        Long id,
        Long productoId,
        String nombreSnapshot,
        Integer cantidad,
        BigDecimal precioUnitario,
        BigDecimal subtotal
) {
}