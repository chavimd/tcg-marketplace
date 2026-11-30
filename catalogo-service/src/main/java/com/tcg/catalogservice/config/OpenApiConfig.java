package com.tcg.catalogservice.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Metadatos de la documentación OpenAPI (Swagger UI) de catalogo-service.
 */
@Configuration
public class OpenApiConfig {

    /** Nombre del esquema JWT al que apuntan las anotaciones @SecurityRequirement. */
    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .servers(List.of(new Server().url("/").description("Mismo origen que esta pagina (directo o via gateway)")))
                .info(new Info()
                        .title("Black Deck TCG - catalogo-service")
                        .version("v1")
                        .description("Catálogo de juegos, cartas y productos sellados, inventario de los usuarios, carrito y órdenes de compra."))
                .components(new Components().addSecuritySchemes(BEARER_AUTH,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Pega el accessToken que devuelve POST /api/auth/login (sin escribir la palabra Bearer).")));
    }
}
