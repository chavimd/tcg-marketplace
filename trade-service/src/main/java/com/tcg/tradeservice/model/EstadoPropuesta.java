package com.tcg.tradeservice.model;

public enum EstadoPropuesta {
    PENDIENTE,
    ACEPTADA,
    RECHAZADA,
    CANCELADA,
    /** Venció sin respuesta; la marca el job programado, no un usuario. */
    EXPIRADA
}
