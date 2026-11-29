package com.tcg.authservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JwtServiceTests {

    private final JwtService jwtService = new JwtService(
            "a-test-secret-that-is-at-least-thirty-two-bytes", 3600, 604800);

    @Test
    void generatedTokenContainsUsernameAndExpiration() {
        var claims = jwtService.parseToken(jwtService.generateToken(7L, "collector", "CLIENTE"));

        assertEquals("collector", claims.getSubject());
        assertEquals(7L, claims.get("uid", Long.class));
        assertEquals("CLIENTE", claims.get("role", String.class));
        assertEquals("access", claims.get("typ", String.class));
        assertFalse(jwtService.esRefresh(claims));
        assertEquals(3600, (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000);
    }

    @Test
    void refreshTokenCarriesTypeAndJti() {
        Claims claims = jwtService.parseToken(jwtService.generateRefreshToken(7L, "jti-123"));

        assertEquals("7", claims.getSubject());
        assertEquals(7L, claims.get("uid", Long.class));
        assertEquals("refresh", claims.get("typ", String.class));
        assertEquals("jti-123", claims.getId());
        assertTrue(jwtService.esRefresh(claims));
        assertEquals(604800,
                (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000);
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        String token = new JwtService("another-test-secret-that-is-also-over-thirty-two-bytes", 3600, 604800)
                .generateToken(7L, "collector", "CLIENTE");

        assertThrows(JwtException.class, () -> jwtService.parseToken(token));
    }

    @Test
    void rejectsShortSigningSecret() {
        assertThrows(IllegalArgumentException.class, () -> new JwtService("short", 3600, 604800));
    }
}
