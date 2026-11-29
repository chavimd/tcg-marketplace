package com.tcg.catalogservice.dto;

import java.math.BigDecimal;
import java.util.List;

public record CarritoResponse(
        Long carritoId,
        List<CarritoItemResponse> items,
        BigDecimal total,
        Integer totalItems
) {
}