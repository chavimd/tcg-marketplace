package com.tcg.catalogservice.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.tcg.catalogservice.config.OpenApiConfig;
import com.tcg.catalogservice.dto.CartaRequest;
import com.tcg.catalogservice.dto.CartaResponse;
import com.tcg.catalogservice.dto.EstadoPublicacionRequest;
import com.tcg.catalogservice.dto.JuegoResponse;
import com.tcg.catalogservice.dto.JuegoRequest;
import com.tcg.catalogservice.dto.ProductoRequest;
import com.tcg.catalogservice.dto.ProductoResponse;
import com.tcg.catalogservice.dto.PrecioPublicacionRequest;
import com.tcg.catalogservice.dto.PublicacionGrantRequest;
import com.tcg.catalogservice.dto.PublicacionResponse;
import com.tcg.catalogservice.dto.PublicarCartaRequest;
import com.tcg.catalogservice.service.CatalogoService;
import com.tcg.catalogservice.service.ImageStorageService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Tag(name = "Catálogo", description = "Juegos, cartas, productos sellados, publicaciones e inventario de los usuarios.")
@RestController
@RequestMapping("/api")
public class CatalogoController {

    private final CatalogoService catalogoService;
    private final ImageStorageService imageStorageService;

    public CatalogoController(CatalogoService catalogoService, ImageStorageService imageStorageService) {
        this.catalogoService = catalogoService;
        this.imageStorageService = imageStorageService;
    }

    @Operation(
            summary = "Listar juegos",
            description = "Devuelve los juegos de cartas disponibles en el marketplace.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Lista de juegos")
            })
    @GetMapping("/games")
    public List<JuegoResponse> games() {
        return catalogoService.listGames();
    }

    @Operation(
            summary = "Crear un juego",
            description = "Solo ADMIN. Registra un juego de cartas nuevo.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "201", description = "Juego creado"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "409", description = "Ese juego ya existe")
            })
    @PostMapping("/games")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public JuegoResponse createGame(@Valid @RequestBody JuegoRequest request) {
        return catalogoService.createGame(request);
    }

    @Operation(
            summary = "Buscar cartas",
            description = "Lista paginada de cartas del catálogo, con filtros opcionales.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Página de cartas"),
                    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos (página >= 0, tamaño entre 1 y 100)")
            })
    @GetMapping("/cards")
    public Page<CartaResponse> searchCards(
            @Parameter(description = "Filtra por juego") @RequestParam(required = false) String game,
            @Parameter(description = "Filtra por rareza") @RequestParam(required = false) String rarity,
            @Parameter(description = "Texto de búsqueda") @RequestParam(required = false) String q,
            @Parameter(description = "Número de página, empezando en 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Tamaño de página (entre 1 y 100)") @RequestParam(defaultValue = "20") int size) {
        return catalogoService.searchCards(
                game, rarity, q, pageRequest(page, size, Sort.by("nombre").ascending()));
    }

    @Operation(
            summary = "Ver una carta",
            description = "Devuelve el detalle de una carta del catálogo.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Detalle de la carta"),
                    @ApiResponse(responseCode = "404", description = "Carta no encontrada")
            })
    @GetMapping("/cards/{id}")
    public CartaResponse getCard(@PathVariable Long id) {
        return catalogoService.getCard(id);
    }

    @Operation(
            summary = "Buscar productos sellados",
            description = "Lista paginada de productos sellados, con filtros opcionales.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Página de productos"),
                    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos (página >= 0, tamaño entre 1 y 100)")
            })
    @GetMapping("/products")
    public Page<ProductoResponse> products(
            @Parameter(description = "Filtra por juego") @RequestParam(required = false) String game,
            @Parameter(description = "Filtra por tipo de producto") @RequestParam(required = false) String tipo,
            @Parameter(description = "Filtra por idioma") @RequestParam(required = false) String idioma,
            @Parameter(description = "Texto de búsqueda") @RequestParam(required = false) String q,
            @Parameter(description = "Si es true, devuelve solo productos activos") @RequestParam(defaultValue = "true") boolean soloActivos,
            @Parameter(description = "Número de página, empezando en 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Tamaño de página (entre 1 y 100)") @RequestParam(defaultValue = "24") int size) {
        return catalogoService.searchProducts(
                game, tipo, idioma, q, soloActivos,
                pageRequest(page, size, Sort.by("nombre").ascending()));
    }

    @Operation(
            summary = "Ver un producto",
            description = "Devuelve el detalle de un producto sellado.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Detalle del producto"),
                    @ApiResponse(responseCode = "404", description = "Producto no encontrado")
            })
    @GetMapping("/products/{id}")
    public ProductoResponse getProduct(@PathVariable Long id) {
        return catalogoService.getProduct(id);
    }

    @Operation(
            summary = "Crear un producto",
            description = "Solo ADMIN. Registra un producto sellado nuevo.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "201", description = "Producto creado"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "404", description = "Juego no encontrado"),
                    @ApiResponse(responseCode = "409", description = "Ya existe un producto equivalente")
            })
    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ProductoResponse createProduct(@Valid @RequestBody ProductoRequest request) {
        return catalogoService.createProduct(request);
    }

    @Operation(
            summary = "Actualizar un producto",
            description = "Solo ADMIN. Modifica los datos de un producto sellado.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "Producto actualizado"),
                    @ApiResponse(responseCode = "400", description = "Datos inválidos (por ejemplo precio o stock incorrectos)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "404", description = "Producto o juego no encontrado")
            })
    @PatchMapping("/products/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ProductoResponse updateProduct(@PathVariable Long id, @Valid @RequestBody ProductoRequest request) {
        return catalogoService.updateProduct(id, request);
    }

    @Operation(
            summary = "Ajustar el stock de un producto",
            description = "Solo ADMIN. Suma o resta unidades al stock de un producto.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "Stock actualizado"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "404", description = "Producto no encontrado"),
                    @ApiResponse(responseCode = "409", description = "Stock insuficiente")
            })
    @PatchMapping("/products/{id}/stock")
    @PreAuthorize("hasRole('ADMIN')")
    public ProductoResponse adjustStock(@PathVariable Long id, @Parameter(description = "Cantidad a sumar al stock; usa un valor negativo para restar") @RequestParam int delta) {
        return catalogoService.updateStock(id, delta);
    }

    @Operation(
            summary = "Crear una carta",
            description = "Solo ADMIN. Agrega una carta nueva al catálogo.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "201", description = "Carta creada"),
                    @ApiResponse(responseCode = "400", description = "Datos o parámetros inválidos"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "404", description = "Juego no encontrado"),
                    @ApiResponse(responseCode = "409", description = "Ya existe una carta con ese juego, set y nombre")
            })
    @PostMapping("/cards")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public CartaResponse createCard(@Valid @RequestBody CartaRequest request) {
        return catalogoService.createCard(request);
    }

    @Operation(
            summary = "Buscar publicaciones",
            description = "Lista paginada de cartas publicadas para trueque. El token es opcional.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Página de publicaciones"),
                    @ApiResponse(responseCode = "400", description = "Parámetros de paginación inválidos (página >= 0, tamaño entre 1 y 100)")
            })
    @GetMapping("/publications")
    public Page<PublicacionResponse> publications(
            @Parameter(hidden = true) Authentication authentication,
            @Parameter(description = "Filtra por juego") @RequestParam(required = false) String game,
            @Parameter(description = "Filtra por rareza") @RequestParam(required = false) String rarity,
            @Parameter(description = "Texto de búsqueda") @RequestParam(required = false) String q,
            @Parameter(description = "Número de página, empezando en 0") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Tamaño de página (entre 1 y 100)") @RequestParam(defaultValue = "20") int size) {
        return catalogoService.searchAvailable(
                optionalUserId(authentication),
                game,
                rarity,
                q,
                pageRequest(page, size, Sort.by("createdAt").descending()));
    }

    @Operation(
            summary = "Ver una publicación",
            description = "Devuelve el detalle de una publicación.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Detalle de la publicación"),
                    @ApiResponse(responseCode = "404", description = "Publicación no encontrada")
            })
    @GetMapping("/publications/{id}")
    public PublicacionResponse publication(@PathVariable Long id) {
        return catalogoService.getPublication(id);
    }

    @Operation(
            summary = "Ver mi inventario",
            description = "Devuelve las cartas del usuario autenticado.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "Inventario del usuario"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido")
            })
    @GetMapping("/inventory/me")
    public List<PublicacionResponse> myInventory(@Parameter(hidden = true) Authentication authentication) {
        return catalogoService.myPublications(requireUserId(authentication));
    }

    @Operation(
            summary = "Publicar una de mis cartas",
            description = "Cualquier usuario autenticado publica una carta del catálogo que tiene para cambiar. "
                    + "El precio es opcional: sin precio la carta solo se cambia por otras cartas; con precio, "
                    + "el dueño también acepta dinero (se acuerda por el chat). Si ya la tenía publicada, suma unidades.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "201", description = "Carta publicada (o unidades sumadas)"),
                    @ApiResponse(responseCode = "400", description = "Datos inválidos (cantidad, precio o estado)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "La carta no existe en el catálogo"),
                    @ApiResponse(responseCode = "409", description = "Ya la tiene publicada con otro estado de conservación")
            })
    @PostMapping("/inventory/me")
    @ResponseStatus(HttpStatus.CREATED)
    public PublicacionResponse publishMyCard(
            @Parameter(hidden = true) Authentication authentication,
            @Valid @RequestBody PublicarCartaRequest request) {
        return catalogoService.publishMyCard(requireUserId(authentication), request);
    }

    @Operation(
            summary = "Poner, cambiar o quitar el precio de una publicación mía",
            description = "Con precioUnitario se fija o cambia el precio; sin él (null) se quita y la carta "
                    + "queda como solo trueque.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "Precio actualizado"),
                    @ApiResponse(responseCode = "400", description = "Precio inválido"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "Publicación no encontrada")
            })
    @PatchMapping("/inventory/{id}/price")
    public PublicacionResponse updatePrice(
            @Parameter(hidden = true) Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody PrecioPublicacionRequest request) {
        return catalogoService.updatePrice(requireUserId(authentication), id, request);
    }

    @Operation(
            summary = "Entregar cartas a un usuario",
            description = "Solo ADMIN. Agrega una carta al inventario de un usuario.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "201", description = "Publicación creada"),
                    @ApiResponse(responseCode = "400", description = "Datos inválidos (por ejemplo precio incorrecto)"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "404", description = "Usuario o carta no encontrados")
            })
    @PostMapping("/inventory/grants")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public PublicacionResponse grantInventory(@Valid @RequestBody PublicacionGrantRequest request) {
        return catalogoService.grantInventory(request);
    }

    @Operation(
            summary = "Cambiar el estado de una publicación",
            description = "Cambia el estado de una publicación del usuario autenticado. El estado RESERVADA lo gestiona solo el sistema de trueques.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "Estado actualizado"),
                    @ApiResponse(responseCode = "400", description = "Estado inválido"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "404", description = "Publicación no encontrada"),
                    @ApiResponse(responseCode = "409", description = "La publicación no puede pasar a ese estado")
            })
    @PatchMapping("/inventory/{id}/status")
    public PublicacionResponse updateStatus(
            @Parameter(hidden = true) Authentication authentication,
            @PathVariable Long id,
            @Valid @RequestBody EstadoPublicacionRequest request) {
        return catalogoService.updateStatus(requireUserId(authentication), id, request.estado());
    }

    @Operation(
            summary = "Subir una imagen",
            description = "Solo ADMIN. Sube una imagen al almacenamiento y devuelve su URL.",
            security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH),
            responses = {
                    @ApiResponse(responseCode = "200", description = "URL de la imagen subida"),
                    @ApiResponse(responseCode = "400", description = "Archivo inválido"),
                    @ApiResponse(responseCode = "401", description = "No autenticado: falta el token o no es válido"),
                    @ApiResponse(responseCode = "403", description = "Requiere rol ADMIN"),
                    @ApiResponse(responseCode = "503", description = "Almacenamiento de imágenes no disponible")
            })
    @PostMapping(value = "/admin/images", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.Map<String, String> uploadImage(
            @Parameter(description = "Archivo de imagen a subir") @RequestParam("file") MultipartFile file,
            @Parameter(description = "Carpeta de destino (opcional)") @RequestParam(value = "folder", required = false) String folder) throws java.io.IOException {
        String url = imageStorageService.upload(file, folder);
        return java.util.Map.of("url", url);
    }

    private PageRequest pageRequest(int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La página debe ser >= 0 y el tamaño debe estar entre 1 y 100");
        }
        return PageRequest.of(page, size, sort);
    }

    private Long requireUserId(Authentication authentication) {
        Long userId = optionalUserId(authentication);
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token sin identificador de usuario");
        }
        return userId;
    }

    private Long optionalUserId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getDetails() instanceof Long userId ? userId : null;
    }
}
