package com.tcg.authservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.tcg.authservice.config.OpenApiConfig;
import com.tcg.authservice.dto.AuthResponse;
import com.tcg.authservice.dto.ChangePasswordRequest;
import com.tcg.authservice.dto.LoginRequest;
import com.tcg.authservice.dto.RefreshRequest;
import com.tcg.authservice.dto.RegisterRequest;
import com.tcg.authservice.dto.UserResponse;
import com.tcg.authservice.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Autenticación", description = "Registro, inicio de sesión y gestión de la sesión con tokens JWT.")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(
            summary = "Registrar un usuario",
            description = "Crea una cuenta nueva y devuelve los tokens de sesión.",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Usuario creado"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "409", description = "El usuario o el correo ya están registrados")
            })
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @Operation(
            summary = "Iniciar sesión",
            description = "Valida las credenciales y devuelve un access token y un refresh token.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Sesión iniciada"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "401", description = "Usuario o contraseña incorrectos")
            })
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @Operation(
            summary = "Renovar la sesión",
            description = "Cambia un refresh token válido por un nuevo par de tokens.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Tokens renovados"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "401", description = "Refresh token inválido, revocado o vencido")
            })
    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request);
    }

    @Operation(
            summary = "Cerrar sesión",
            description = "Revoca el refresh token enviado.",
            responses = {
                    @ApiResponse(responseCode = "204", description = "Sesión cerrada"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos")
            })
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
    }

    @Operation(
            summary = "Cambiar mi contraseña",
            description = "Cambia la contraseña del usuario autenticado; la nueva debe ser distinta de la actual.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "204", description = "Contraseña actualizada"),
                    @ApiResponse(responseCode = "400", description = "Datos inválidos, contraseña actual incorrecta o nueva igual a la actual"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido")
            })
    @PatchMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @Parameter(hidden = true) Authentication authentication,
            @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(authentication.getName(), request);
    }

    @Operation(
            summary = "Ver mi perfil",
            description = "Devuelve los datos del usuario autenticado.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "Perfil del usuario"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "Usuario no encontrado")
            })
    @GetMapping("/me")
    public UserResponse currentUser(@Parameter(hidden = true) Authentication authentication) {
        return authService.getCurrentUser(authentication.getName());
    }

    @Operation(
            summary = "Listar usuarios",
            description = "Solo ADMIN. Devuelve todos los usuarios registrados.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "Lista de usuarios"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN")
            })
    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    public List<UserResponse> users() {
        return authService.listUsers();
    }
}
