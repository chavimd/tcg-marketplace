package com.tcg.catalogservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ProductoRequest(
        @NotNull Long juegoId,
        @NotBlank String nombre,
        @NotBlank String tipoProducto,
        String setColeccion,
        @NotNull @DecimalMin("0.01") BigDecimal precioReferencia,
        String descripcion,
        String idioma,
        @Min(0) Integer stock,
        Boolean destacado,
        Boolean activo,
        String imagenUrl
) {
}