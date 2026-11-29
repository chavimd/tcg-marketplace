package com.tcg.gateway.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Límite de peticiones en memoria para los endpoints sensibles (login, checkout y
 * subida de imágenes). Es una ventana fija de un minuto por cliente; suficiente
 * para una instancia local del gateway y sin dependencias externas.
 *
 * Corre antes de la validación JWT (orden -2) para frenar también los intentos
 * de login con credenciales inválidas.
 */
@Component
public class RateLimitFilter implements GlobalFilter, Ordered {

    private static final long VENTANA_MS = 60_000L;

    private final boolean enabled;
    private final int loginPorMinuto;
    private final int checkoutPorMinuto;
    private final int subidaPorMinuto;
    private final ConcurrentHashMap<String, Ventana> ventanas = new ConcurrentHashMap<>();
    private final AtomicLong llamadas = new AtomicLong();

    public RateLimitFilter(
            @Value("${app.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.rate-limit.login-per-minute:10}") int loginPorMinuto,
            @Value("${app.rate-limit.checkout-per-minute:10}") int checkoutPorMinuto,
            @Value("${app.rate-limit.upload-per-minute:20}") int subidaPorMinuto) {
        this.enabled = enabled;
        this.loginPorMinuto = loginPorMinuto;
        this.checkoutPorMinuto = checkoutPorMinuto;
        this.subidaPorMinuto = subidaPorMinuto;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (!enabled || exchange.getRequest().getMethod() == HttpMethod.OPTIONS) {
            return chain.filter(exchange);
        }
        Regla regla = elegirRegla(exchange.getRequest());
        if (regla == null) {
            return chain.filter(exchange);
        }

        String clave = regla.nombre() + "|" + cliente(exchange.getRequest(), regla);
        Decision decision = permitir(clave, regla.limite());
        if (decision.permitido()) {
            return chain.filter(exchange);
        }
        return demasiadasSolicitudes(exchange.getResponse(), decision.segundosParaReintentar());
    }

    @Override
    public int getOrder() {
        return -2;
    }

    private Regla elegirRegla(ServerHttpRequest request) {
        if (request.getMethod() != HttpMethod.POST) {
            return null;
        }
        String path = request.getURI().getPath();
        return switch (path) {
            case "/api/auth/login", "/api/auth/register", "/api/auth/refresh" ->
                    new Regla("login", loginPorMinuto);
            case "/api/orders/checkout" -> new Regla("checkout", checkoutPorMinuto);
            case "/api/admin/images" -> new Regla("upload", subidaPorMinuto);
            default -> null;
        };
    }

    /**
     * IP real del cliente (nginx del frontend agrega X-Forwarded-For) más un hash
     * del token, para que dos usuarios detrás del mismo proxy no compartan cupo
     * en checkout y subidas.
     */
    private String cliente(ServerHttpRequest request, Regla regla) {
        String ip = ip(request);
        if (!"login".equals(regla.nombre())) {
            String authorization = request.getHeaders().getFirst("Authorization");
            if (authorization != null && !authorization.isBlank()) {
                return ip + "|" + Integer.toHexString(authorization.hashCode());
            }
        }
        return ip;
    }

    private String ip(ServerHttpRequest request) {
        // X-Real-IP lo escribe nginx y sobrescribe lo que mande el cliente; es la
        // fuente más confiable cuando la app se sirve detrás del frontend.
        String real = request.getHeaders().getFirst("X-Real-IP");
        if (real != null && !real.isBlank()) {
            return real.trim();
        }
        String forwarded = request.getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            // El proxy agrega la IP real al final de la cadena.
            String[] partes = forwarded.split(",");
            return partes[partes.length - 1].trim();
        }
        InetSocketAddress remoto = request.getRemoteAddress();
        return remoto == null || remoto.getAddress() == null
                ? "desconocido"
                : remoto.getAddress().getHostAddress();
    }

    private Decision permitir(String clave, int limite) {
        long ahora = System.currentTimeMillis();
        Ventana ventana = ventanas.compute(clave, (k, actual) -> {
            if (actual == null || ahora - actual.inicio >= VENTANA_MS) {
                return new Ventana(ahora, 1);
            }
            actual.usos++;
            return actual;
        });
        if (llamadas.incrementAndGet() % 256 == 0) {
            limpiar(ahora);
        }
        if (ventana.usos <= limite) {
            return new Decision(true, 0);
        }
        long restante = Math.max(1, (VENTANA_MS - (ahora - ventana.inicio) + 999) / 1000);
        return new Decision(false, restante);
    }

    private void limpiar(long ahora) {
        ventanas.entrySet().removeIf(e -> ahora - e.getValue().inicio >= 2 * VENTANA_MS);
    }

    private Mono<Void> demasiadasSolicitudes(ServerHttpResponse response, long segundos) {
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set("Retry-After", String.valueOf(segundos));
        byte[] cuerpo = ("{\"status\":429,\"error\":\"Too Many Requests\","
                + "\"message\":\"Demasiadas solicitudes. Esperá unos segundos y volvé a intentar.\"}")
                .getBytes(StandardCharsets.UTF_8);
        DataBuffer buffer = response.bufferFactory().wrap(cuerpo);
        return response.writeWith(Mono.just(buffer));
    }

    private record Regla(String nombre, int limite) {
    }

    private record Decision(boolean permitido, long segundosParaReintentar) {
    }

    private static final class Ventana {
        private final long inicio;
        private int usos;

        private Ventana(long inicio, int usos) {
            this.inicio = inicio;
            this.usos = usos;
        }
    }
}
