package com.tcg.catalogservice.dto;

/**
 * Resultado de un checkout. {@code creado} es false cuando la clave de
 * idempotencia ya había producido una orden y se devuelve la existente.
 */
public record CheckoutResult(OrdenResponse orden, boolean creado) {
}
