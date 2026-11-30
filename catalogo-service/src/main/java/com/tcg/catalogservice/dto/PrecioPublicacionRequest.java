package com.tcg.catalogservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;

import java.math.BigDecimal;

/** Pone, cambia o quita (null) el precio de una publicación propia. */
public record PrecioPublicacionRequest(
        @Schema(description = "Nuevo precio en Bs. Null o ausente quita el precio (solo trueque)",
                example = "150.00", nullable = true)
        @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal precioUnitario) {
}
