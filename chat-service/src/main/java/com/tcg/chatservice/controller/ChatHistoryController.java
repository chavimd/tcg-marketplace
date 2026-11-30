package com.tcg.chatservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.tcg.chatservice.config.OpenApiConfig;
import com.tcg.chatservice.dto.ChatMessage;
import com.tcg.chatservice.service.ChatService;
import com.tcg.chatservice.service.TradeAuthorizationClient;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
@Tag(name = "Chat", description = "Historial de mensajes de un trueque. El chat en vivo usa WebSocket en /ws.")
@RestController
public class ChatHistoryController {

    private final TradeAuthorizationClient tradeAuthorizationClient;
    private final ChatService chatService;

    public ChatHistoryController(TradeAuthorizationClient tradeAuthorizationClient, ChatService chatService) {
        this.tradeAuthorizationClient = tradeAuthorizationClient;
        this.chatService = chatService;
    }

    @Operation(
            summary = "Ver el historial de un trueque",
            description = "Devuelve los mensajes de un trueque. Solo pueden verlo quienes participan en él.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Mensajes del trueque"),
                    @ApiResponse(responseCode = "400", description = "Identificador de trueque inválido"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "No participas en este trueque"),
                    @ApiResponse(responseCode = "502", description = "No se pudo validar el trueque con trade-service")
            })
    @GetMapping("/api/trades/{tradeId}/messages")
    public List<ChatMessage> history(@Parameter(hidden = true) Authentication authentication, @PathVariable long tradeId) {
        if (tradeId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador de trueque inválido");
        }
        if (authentication == null || !(authentication.getCredentials() instanceof String token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token sin credenciales");
        }
        var participants = tradeAuthorizationClient.getParticipants(tradeId, token);
        String username = authentication.getName();
        if (!username.equals(participants.proposerUsername())
                && !username.equals(participants.recipientUsername())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No participas en este trueque");
        }
        return chatService.historial(tradeId);
    }
}
