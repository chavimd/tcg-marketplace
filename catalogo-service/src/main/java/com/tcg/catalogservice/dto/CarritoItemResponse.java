package com.tcg.catalogservice.dto;

import java.math.BigDecimal;

public record CarritoItemResponse(
        Long id,
        Long productoId,
        String nombre,
        String imagenUrl,
        BigDecimal precioUnitario,
        Integer cantidad,
        BigDecimal subtotal
) {
}