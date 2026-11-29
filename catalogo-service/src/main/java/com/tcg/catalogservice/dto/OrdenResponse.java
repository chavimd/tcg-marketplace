package com.tcg.catalogservice.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record OrdenResponse(
        Long id,
        BigDecimal total,
        String estado,
        String metodoPago,
        String direccionEnvio,
        String notas,
        OffsetDateTime createdAt,
        String comprador,
        List<DetalleOrdenResponse> items
) {
}
