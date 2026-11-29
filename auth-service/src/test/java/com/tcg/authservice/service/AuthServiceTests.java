package com.tcg.authservice.service;

import com.tcg.authservice.dto.ChangePasswordRequest;
import com.tcg.authservice.dto.LoginRequest;
import com.tcg.authservice.dto.RefreshRequest;
import com.tcg.authservice.dto.RegisterRequest;
import com.tcg.authservice.model.RefreshToken;
import com.tcg.authservice.model.Usuario;
import com.tcg.authservice.repository.RefreshTokenRepository;
import com.tcg.authservice.repository.UsuarioRepository;
import com.tcg.authservice.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTests {

    private static final String SECRET = "a-test-secret-that-is-at-least-thirty-two-bytes";

    private final UsuarioRepository usuarioRepository = mock(UsuarioRepository.class);
    private final RefreshTokenRepository refreshTokenRepository = mock(RefreshTokenRepository.class);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final JwtService jwtService = new JwtService(SECRET, 3600, 604800);
    private final AuthService authService = new AuthService(
            usuarioRepository, refreshTokenRepository, passwordEncoder, jwtService);

    @Test
    void registrationHashesPasswordAndReturnsSignedToken() {
        when(usuarioRepository.existsByUsername("collector")).thenReturn(false);
        when(usuarioRepository.existsByEmail("collector@example.com")).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(invocation -> {
            Usuario usuario = invocation.getArgument(0);
            usuario.setId(7L);
            return usuario;
        });

        var response = authService.register(
                new RegisterRequest("collector", "collector@example.com", "password123"));

        assertEquals(7L, response.user().id());
        assertEquals("collector", jwtService.parseToken(response.accessToken()).getSubject());
        assertTrue(jwtService.esRefresh(jwtService.parseToken(response.refreshToken())));
        verify(refreshTokenRepository).save(any(RefreshToken.class));
        verify(usuarioRepository).save(org.mockito.ArgumentMatchers.argThat(
                usuario -> passwordEncoder.matches("password123", usuario.getPasswordHash())));
    }

    @Test
    void loginAcceptsMatchingPasswordAndReturnsToken() {
        Usuario usuario = usuario(7L, "collector", "password123");
        when(usuarioRepository.findByUsername("collector")).thenReturn(Optional.of(usuario));

        var response = authService.login(new LoginRequest("collector", "password123"));

        assertEquals("collector", jwtService.parseToken(response.accessToken()).getSubject());
        assertEquals("collector", response.user().username());
        assertThrows(ResponseStatusException.class,
                () -> authService.login(new LoginRequest("collector", "wrong-password")));
    }

    @Test
    void refreshRotatesTheTokenAndIssuesANewPair() {
        Usuario usuario = usuario(7L, "collector", "password123");
        String refresh = jwtService.generateRefreshToken(7L, "jti-1");
        RefreshToken guardado = new RefreshToken(
                usuario, "hash", Instant.now().plusSeconds(600));
        when(refreshTokenRepository.findByTokenHashForUpdate(anyString()))
                .thenReturn(Optional.of(guardado));

        var response = authService.refresh(new RefreshRequest(refresh));

        assertEquals("collector", jwtService.parseToken(response.accessToken()).getSubject());
        assertTrue(jwtService.esRefresh(jwtService.parseToken(response.refreshToken())));
        assertTrue(guardado.isRevoked());
    }

    @Test
    void refreshRejectsRevokedOrMissingToken() {
        Usuario usuario = usuario(7L, "collector", "password123");
        String refresh = jwtService.generateRefreshToken(7L, "jti-1");
        RefreshToken revocado = new RefreshToken(
                usuario, "hash", Instant.now().plusSeconds(600));
        revocado.setRevoked(true);
        when(refreshTokenRepository.findByTokenHashForUpdate(anyString()))
                .thenReturn(Optional.of(revocado));

        var error = assertThrows(ResponseStatusException.class,
                () -> authService.refresh(new RefreshRequest(refresh)));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());

        when(refreshTokenRepository.findByTokenHashForUpdate(anyString()))
                .thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class,
                () -> authService.refresh(new RefreshRequest(refresh)));
    }

    @Test
    void refreshRejectsExpiredStoredToken() {
        Usuario usuario = usuario(7L, "collector", "password123");
        String refresh = jwtService.generateRefreshToken(7L, "jti-1");
        RefreshToken vencido = new RefreshToken(
                usuario, "hash", Instant.now().minusSeconds(60));
        when(refreshTokenRepository.findByTokenHashForUpdate(anyString()))
                .thenReturn(Optional.of(vencido));

        var error = assertThrows(ResponseStatusException.class,
                () -> authService.refresh(new RefreshRequest(refresh)));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
    }

    @Test
    void accessTokenCannotBeUsedAsRefresh() {
        String access = jwtService.generateToken(7L, "collector", "CLIENTE");

        var error = assertThrows(ResponseStatusException.class,
                () -> authService.refresh(new RefreshRequest(access)));
        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verify(refreshTokenRepository, never()).findByTokenHashForUpdate(anyString());
    }

    @Test
    void changePasswordVerifiesCurrentAndRevokesSessions() {
        Usuario usuario = usuario(7L, "collector", "password123");
        when(usuarioRepository.findByUsername("collector")).thenReturn(Optional.of(usuario));

        authService.changePassword("collector",
                new ChangePasswordRequest("password123", "nuevaClave123"));

        assertTrue(passwordEncoder.matches("nuevaClave123", usuario.getPasswordHash()));
        verify(refreshTokenRepository).revocarTodos(7L);
    }

    @Test
    void changePasswordRejectsWrongCurrentPassword() {
        Usuario usuario = usuario(7L, "collector", "password123");
        when(usuarioRepository.findByUsername("collector")).thenReturn(Optional.of(usuario));

        var error = assertThrows(ResponseStatusException.class,
                () -> authService.changePassword("collector",
                        new ChangePasswordRequest("incorrecta", "nuevaClave123")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(refreshTokenRepository, never()).revocarTodos(any());
        assertFalse(passwordEncoder.matches("nuevaClave123", usuario.getPasswordHash()));
    }

    private static Usuario usuario(Long id, String username, String password) {
        Usuario usuario = new Usuario();
        usuario.setId(id);
        usuario.setUsername(username);
        usuario.setEmail(username + "@example.com");
        usuario.setPasswordHash(new BCryptPasswordEncoder().encode(password));
        return usuario;
    }
}
