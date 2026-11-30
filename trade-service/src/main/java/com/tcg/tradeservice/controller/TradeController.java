package com.tcg.tradeservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.tcg.tradeservice.config.OpenApiConfig;
import com.tcg.tradeservice.dto.CreateTradeRequest;
import com.tcg.tradeservice.dto.PropuestaResponse;
import com.tcg.tradeservice.model.EstadoPropuesta;
import com.tcg.tradeservice.service.TradeService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Trueques", description = "Propuestas de trueque de cartas entre usuarios.")
@RestController
@RequestMapping("/api/trades")
public class TradeController {

    private final TradeService tradeService;

    public TradeController(TradeService tradeService) {
        this.tradeService = tradeService;
    }

    @Operation(
            summary = "Crear una propuesta de trueque",
            description = "Crea una propuesta de intercambio de cartas hacia otro usuario.",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Propuesta creada"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "Publicación o usuario no encontrado"),
                    @ApiResponse(responseCode = "409", description = "Conflicto con el estado actual de las publicaciones")
            })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PropuestaResponse create(
            @Parameter(hidden = true) Authentication authentication,
            @Valid @RequestBody CreateTradeRequest request) {
        return tradeService.create(requireUserId(authentication), request);
    }

    @Operation(
            summary = "Ver mis propuestas",
            description = "Lista paginada de las propuestas en las que participa el usuario autenticado.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Página de propuestas"),
                    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos (página >= 0, tamaño entre 1 y 100)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido")
            })
    @GetMapping
    public Page<PropuestaResponse> list(
            @Parameter(hidden = true) Authentication authentication,
            @Parameter(description = "Filtra por estado de la propuesta") @RequestParam(required = false) EstadoPropuesta estado,
            @Parameter(description = "Número de página, empezando en 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Tamaño de página (entre 1 y 100)") @RequestParam(defaultValue = "20") int size) {
        return tradeService.listForUser(requireUserId(authentication), estado, pageRequest(page, size));
    }

    @Operation(
            summary = "Listar todas las propuestas",
            description = "Solo ADMIN. Lista paginada de las propuestas de todos los usuarios.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Página de propuestas"),
                    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos (página >= 0, tamaño entre 1 y 100)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN")
            })
    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public Page<PropuestaResponse> listAll(
            @Parameter(description = "Filtra por estado de la propuesta") @RequestParam(required = false) EstadoPropuesta estado,
            @Parameter(description = "Número de página, empezando en 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Tamaño de página (entre 1 y 100)") @RequestParam(defaultValue = "20") int size) {
        return tradeService.listAll(estado, pageRequest(page, size));
    }

    @Operation(
            summary = "Resumen de propuestas por estado",
            description = "Solo ADMIN. Devuelve cuántas propuestas hay en cada estado.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Cantidad de propuestas por estado"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN")
            })
    @GetMapping("/admin/resumen")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Long> resumen() {
        return tradeService.resumenPorEstado();
    }

    @Operation(
            summary = "Ver una propuesta",
            description = "Devuelve el detalle de una propuesta en la que participa el usuario.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Detalle de la propuesta"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "No participas en esta propuesta"),
                    @ApiResponse(responseCode = "404", description = "Propuesta no encontrada")
            })
    @GetMapping("/{id}")
    public PropuestaResponse get(@Parameter(hidden = true) Authentication authentication, @PathVariable Long id) {
        return tradeService.getForUser(id, requireUserId(authentication));
    }

    @Operation(
            summary = "Aceptar una propuesta",
            description = "Acepta una propuesta recibida.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Propuesta aceptada"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "No puedes realizar esta acción sobre la propuesta"),
                    @ApiResponse(responseCode = "404", description = "Propuesta no encontrada"),
                    @ApiResponse(responseCode = "409", description = "La propuesta no está en un estado que permita esta acción")
            })
    @PostMapping("/{id}/accept")
    public PropuestaResponse accept(@Parameter(hidden = true) Authentication authentication, @PathVariable Long id) {
        return tradeService.accept(id, requireUserId(authentication));
    }

    @Operation(
            summary = "Rechazar una propuesta",
            description = "Rechaza una propuesta recibida.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Propuesta rechazada"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "No puedes realizar esta acción sobre la propuesta"),
                    @ApiResponse(responseCode = "404", description = "Propuesta no encontrada"),
                    @ApiResponse(responseCode = "409", description = "La propuesta no está en un estado que permita esta acción")
            })
    @PostMapping("/{id}/reject")
    public PropuestaResponse reject(@Parameter(hidden = true) Authentication authentication, @PathVariable Long id) {
        return tradeService.reject(id, requireUserId(authentication));
    }

    @Operation(
            summary = "Cancelar una propuesta",
            description = "Cancela una propuesta enviada por el usuario.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Propuesta cancelada"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "No puedes realizar esta acción sobre la propuesta"),
                    @ApiResponse(responseCode = "404", description = "Propuesta no encontrada"),
                    @ApiResponse(responseCode = "409", description = "La propuesta no está en un estado que permita esta acción")
            })
    @PostMapping("/{id}/cancel")
    public PropuestaResponse cancel(@Parameter(hidden = true) Authentication authentication, @PathVariable Long id) {
        return tradeService.cancel(id, requireUserId(authentication));
    }

    private PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La página debe ser >= 0 y el tamaño debe estar entre 1 y 100");
        }
        return PageRequest.of(page, size);
    }

    private Long requireUserId(Authentication authentication) {
        if (authentication == null || !(authentication.getDetails() instanceof Long userId)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token sin identificador de usuario");
        }
        return userId;
    }
}
