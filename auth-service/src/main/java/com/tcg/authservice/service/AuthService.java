package com.tcg.authservice.service;

import com.tcg.authservice.dto.AuthResponse;
import com.tcg.authservice.dto.ChangePasswordRequest;
import com.tcg.authservice.dto.LoginRequest;
import com.tcg.authservice.dto.RefreshRequest;
import com.tcg.authservice.dto.RegisterRequest;
import com.tcg.authservice.dto.UserResponse;
import com.tcg.authservice.model.RefreshToken;
import com.tcg.authservice.model.Usuario;
import com.tcg.authservice.repository.RefreshTokenRepository;
import com.tcg.authservice.repository.UsuarioRepository;
import com.tcg.authservice.security.JwtService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class AuthService {

    private final UsuarioRepository usuarioRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UsuarioRepository usuarioRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.usuarioRepository = usuarioRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (usuarioRepository.existsByUsername(request.username())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is already registered");
        }
        if (usuarioRepository.existsByEmail(request.email())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        Usuario usuario = new Usuario();
        usuario.setUsername(request.username());
        usuario.setEmail(request.email());
        usuario.setPasswordHash(passwordEncoder.encode(request.password()));

        return createAuthResponse(usuarioRepository.save(usuario));
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        Usuario usuario = usuarioRepository.findByUsername(request.username())
                .filter(candidate -> passwordEncoder.matches(request.password(), candidate.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid username or password"));

        return createAuthResponse(usuario);
    }

    /**
     * Rotación de un solo uso: el refresh presentado se revoca y se emite un par nuevo.
     * El bloqueo pesimista de la fila hace que dos refresh simultáneos con el mismo
     * token no emitan dos pares válidos.
     */
    @Transactional
    public AuthResponse refresh(RefreshRequest request) {
        Claims claims = parseRefreshToken(request.refreshToken());
        if (!jwtService.esRefresh(claims)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "El token no es un refresh token");
        }

        RefreshToken guardado = refreshTokenRepository
                .findByTokenHashForUpdate(hash(request.refreshToken()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Refresh token inválido"));
        if (guardado.isRevoked()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token revocado");
        }
        if (guardado.getExpiresAt().isBefore(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Refresh token vencido");
        }

        guardado.setRevoked(true);
        return createAuthResponse(guardado.getUsuario());
    }

    /** Idempotente: si el token no existe o ya estaba revocado, no falla. */
    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHashForUpdate(hash(refreshToken))
                .ifPresent(token -> token.setRevoked(true));
    }

    @Transactional
    public void changePassword(String username, ChangePasswordRequest request) {
        Usuario usuario = usuarioRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (!passwordEncoder.matches(request.currentPassword(), usuario.getPasswordHash())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La contraseña actual no es correcta");
        }
        if (passwordEncoder.matches(request.newPassword(), usuario.getPasswordHash())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La nueva contraseña debe ser distinta de la actual");
        }

        usuario.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        // Cierra las sesiones abiertas: los access token viven minutos, los refresh se revocan.
        refreshTokenRepository.revocarTodos(usuario.getId());
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return usuarioRepository.findAll().stream()
                .map(UserResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(String username) {
        Usuario usuario = usuarioRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        return UserResponse.from(usuario);
    }

    private AuthResponse createAuthResponse(Usuario usuario) {
        String accessToken = jwtService.generateToken(
                usuario.getId(), usuario.getUsername(), usuario.getRol());
        String refreshToken = jwtService.generateRefreshToken(
                usuario.getId(), UUID.randomUUID().toString());
        refreshTokenRepository.save(new RefreshToken(
                usuario,
                hash(refreshToken),
                Instant.now().plusSeconds(jwtService.getRefreshExpirationSeconds())));

        return new AuthResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtService.getExpirationSeconds(),
                UserResponse.from(usuario));
    }

    private Claims parseRefreshToken(String token) {
        try {
            return jwtService.parseToken(token);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Refresh token inválido o vencido");
        }
    }

    private static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 no disponible", exception);
        }
    }
}
