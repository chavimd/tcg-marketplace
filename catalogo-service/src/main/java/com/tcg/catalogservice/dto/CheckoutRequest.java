package com.tcg.catalogservice.dto;

public record CheckoutRequest(
        String metodoPago,
        String direccionEnvio,
        String notas
) {
}