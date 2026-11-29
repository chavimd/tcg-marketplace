package com.tcg.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RateLimitFilterTests {

    private static GatewayFilterChain cadena(AtomicInteger enviadas) {
        return request -> {
            enviadas.incrementAndGet();
            return Mono.empty();
        };
    }

    @Test
    void bloqueaElLoginTrasElLimitePorMinuto() {
        RateLimitFilter filter = new RateLimitFilter(true, 2, 2, 2);
        AtomicInteger enviadas = new AtomicInteger();
        GatewayFilterChain chain = cadena(enviadas);

        for (int intento = 0; intento < 2; intento++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.post("/api/auth/login").build());
            filter.filter(exchange, chain).block();
            assertNull(exchange.getResponse().getStatusCode());
        }

        MockServerWebExchange bloqueada = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/login").build());
        filter.filter(bloqueada, chain).block();

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, bloqueada.getResponse().getStatusCode());
        assertTrue(Integer.parseInt(bloqueada.getResponse().getHeaders().getFirst("Retry-After")) > 0);
        assertTrue(bloqueada.getResponse().getBodyAsString().block().contains("Demasiadas solicitudes"));
        assertEquals(2, enviadas.get());
    }

    @Test
    void noLimitaLasLecturasPublicas() {
        RateLimitFilter filter = new RateLimitFilter(true, 1, 1, 1);
        AtomicInteger enviadas = new AtomicInteger();
        GatewayFilterChain chain = cadena(enviadas);

        for (int intento = 0; intento < 10; intento++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/products").build());
            filter.filter(exchange, chain).block();
            assertNull(exchange.getResponse().getStatusCode());
        }

        assertEquals(10, enviadas.get());
    }

    @Test
    void separaElCupoDeCheckoutPorToken() {
        RateLimitFilter filter = new RateLimitFilter(true, 10, 1, 10);
        AtomicInteger enviadas = new AtomicInteger();
        GatewayFilterChain chain = cadena(enviadas);

        for (int intento = 0; intento < 2; intento++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.post("/api/orders/checkout").build());
            filter.filter(exchange, chain).block();
        }

        MockServerWebExchange otroUsuario = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/orders/checkout")
                        .header("Authorization", "Bearer otro-token")
                        .build());
        filter.filter(otroUsuario, chain).block();

        assertNull(otroUsuario.getResponse().getStatusCode());
    }

    @Test
    void deshabilitadoDejaPasarTodo() {
        RateLimitFilter filter = new RateLimitFilter(false, 1, 1, 1);
        AtomicInteger enviadas = new AtomicInteger();
        GatewayFilterChain chain = cadena(enviadas);

        for (int intento = 0; intento < 5; intento++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.post("/api/admin/images").build());
            filter.filter(exchange, chain).block();
        }

        assertEquals(5, enviadas.get());
    }
}
