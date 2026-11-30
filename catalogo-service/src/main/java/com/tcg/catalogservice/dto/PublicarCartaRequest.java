package com.tcg.catalogservice.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/** Una carta que el usuario autenticado tiene y quiere poner a cambiar. */
public record PublicarCartaRequest(
        @Schema(description = "Id de la carta elegida del catálogo", example = "12")
        @NotNull Long cardId,
        @Schema(description = "Cuántas copias tiene. Si se omite, 1", example = "1", defaultValue = "1")
        @Min(1) @Max(999) Integer quantity,
        @Schema(description = "Precio opcional en Bs. Sin precio la carta solo se cambia por otras cartas; "
                + "con precio también acepta dinero", example = "150.00", nullable = true)
        @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal precioUnitario,
        @Schema(description = "Estado de conservación. Si se omite, Mint", example = "Near Mint", nullable = true)
        @Size(max = 30) String estadoConservacion) {
}
