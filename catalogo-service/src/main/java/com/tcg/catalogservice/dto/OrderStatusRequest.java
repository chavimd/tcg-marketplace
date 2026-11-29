package com.tcg.catalogservice.dto;

import jakarta.validation.constraints.NotBlank;

public record OrderStatusRequest(
        @NotBlank(message = "El estado es obligatorio") String estado
) {
}
