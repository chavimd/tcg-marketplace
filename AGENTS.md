# AGENTS.md

Marketplace de **intercambios** de cartas TCG (Pokémon, Yu-Gi-Oh!, Magic). El intercambio es
carta por carta y **sin precio de venta**: el valor de una carta se muestra como “valor de
referencia” y el dinero, si lo hay, se acuerda por chat fuera de la app. Además hay una
**tienda de productos sellados** con carrito y pedidos, sin pago real ni saldo. Código,
comentarios y UI están en español; respetá los nombres de dominio existentes.

## Arquitectura

- Cinco módulos Spring Boot **independientes**, sin `pom.xml` padre ni agregador:
  `api-gateway` (8080), `catalogo-service` (8081), `auth-service` (8082),
  `trade-service` (8083), `chat-service` (8084). Todos comparten PostgreSQL `tcg_db`.
- `api-gateway` sigue en Spring Boot **3.5.15**; los otros cuatro en **4.1.1**. Java 21.
  Boot 4 renombró `server.error.include-message` a `spring.web.error.include-message`:
  no “unifiques” versiones ni propiedades sin probar.
- `frontend/`: React 19 + Vite + TypeScript + Tailwind v4. Vite (5173) hace proxy de
  `/api` y `/ws` a `localhost:8080`. No hay ESLint; el typecheck corre dentro de
  `npm run build`.
- Imágenes: MinIO en Docker (`elestio/minio`, API 9000, consola 9001) vía AWS SDK S3,
  configurado con `STORAGE_*` (`app.storage.s3.*`). `catalogo-service` crea el bucket y su
  política pública en la primera subida (`STORAGE_PUBLIC_READ=true`). **No se usa
  Cloudflare ni ningún servicio de pago**: si no hay `STORAGE_ENDPOINT`, el admin carga la
  imagen por URL. Para otro proveedor S3 basta cambiar las variables, no el código.

## Comandos

```powershell
# Backend: el wrapper NO está en la raíz. Entrá al módulo y ejecutá ahí.
cd trade-service; .\mvnw.cmd test
cd trade-service; .\mvnw.cmd test -Dtest=TradeServiceTests   # un solo test
cd api-gateway;   .\mvnw.cmd spring-boot:run

# Frontend
cd frontend; npm run dev
npm run typecheck   # tsc --noEmit
npm run build       # typecheck + build de producción
```

- No hay comando raíz para correr todo. Tests: auth 13, catálogo 27, trade 14, chat 3, gateway 11.
- Los tests unitarios **no requieren PostgreSQL**: auth/chat usan H2
  (`src/test/resources/application.yml`); catálogo/trade/gateway usan Mockito.
- Los tests de integración (`*/integracion/*IntegrationTests`, en catálogo y trade) levantan
  PostgreSQL 16 con **Testcontainers** y aplican las migraciones de
  `auth-service/src/main/resources/db/migration` con `ddl-auto: validate`. Necesitan Docker
  Desktop prendido; sin Docker se saltan solos (`disabledWithoutDocker`). Corré `mvnw` desde
  la carpeta del módulo: la ruta a las migraciones es relativa (`../auth-service/...`).
- `.env.local` **no se carga solo**: Spring Boot no lee ese archivo. Hay que exportar las
  variables a mano (snippet en el README) o usar `docker compose --env-file .env.local`.

## Base de datos y reglas

- Flyway vive **solo** en `auth-service/src/main/resources/db/migration`. Los demás
  servicios arrancan con `ddl-auto: validate` y nunca crean tablas. Todo cambio de esquema
  es una migración `V*` nueva en ese directorio.
- `ordenes`, `detalle_orden`, `producto_sellado_catalogo` **sí se usan** (tienda y pedidos,
  migraciones V3–V5). Solo `usuarios.saldo_simulado` quedó heredada: no la uses.
- Estados e invariantes (hay CHECKs en la base):
  - `propuesta_trade.estado`: `PENDIENTE|ACEPTADA|RECHAZADA|CANCELADA|EXPIRADA`
  - `item_trade.rol_item`: `OFERTA|SOLICITUD`; `cantidad > 0`
  - `publicacion_inventario.estado_publicacion`: `DISPONIBLE|RESERVADA|OCULTA`
  - `publicacion_inventario.precio_unitario > 0`
  - `ordenes.estado`: `PENDIENTE|PAGADA|ENVIADA|CANCELADA`; desde `PENDIENTE` se puede
    pagar o cancelar, desde `PAGADA` enviar o cancelar; `ENVIADA` y `CANCELADA` son finales.
  - `ordenes.idempotency_key` es opcional y único por comprador (índice parcial). No lo
    dupliques: el checkout lo usa para devolver la orden existente.
- Aceptar un trueque transfiere stock con `SELECT … FOR UPDATE` en una sola transacción
  (`TradeService`). No modifiques stock ni publicaciones por fuera de ese flujo.
- Cuando una publicación queda con stock 0 tras un trueque pasa a `OCULTA`; no se borra
  porque `item_trade` la referencia con `ON DELETE CASCADE` y se perdería el historial.
- Checkout y cancelación de pedidos también bloquean el producto con `findByIdForUpdate`.
  Cancelar una orden `PENDIENTE`/`PAGADA` devuelve el stock; una `ENVIADA` no se cancela.
- Reglas de negocio: solo el receptor acepta/rechaza, solo el emisor cancela, y no se puede
  ofrecer y solicitar la misma `carta.id`.
- Las propuestas `PENDIENTE` vencen: `PropuestaExpirationJob` las pasa a `EXPIRADA` cada
  hora (`TRADES_EXPIRACION_DIAS`, 14 por defecto). No toca stock; una pendiente no reserva.
- Los listados grandes (`/api/trades`, `/api/trades/admin`, `/api/orders/admin`, `/api/orders/me`) devuelven
  `Page<>` con `page`/`size`. Los trueques paginan ids y cargan el detalle después: paginar
  con `EntityGraph` sobre `items` obliga a Hibernate a traer todo en memoria.
- En JPQL con filtros opcionales se usan centinelas (`""`, `-1L`): Hibernate rechaza `null`.

## Gateway y seguridad

- Sesión: access token JWT de 15 min (`JWT_EXPIRATION_SECONDS`) + refresh token de 7 días
  (`JWT_REFRESH_EXPIRATION_SECONDS`), con rotación de un solo uso. El refresh se guarda
  hasheado (SHA-256) en `refresh_tokens` (V8); `logout` y el cambio de contraseña lo revocan.
  El refresh lleva `typ=refresh` y no tiene `role`: el gateway y los servicios lo rechazan
  como access token. El front renueva solo en un 401 y comparte un único refresh en curso.
- Rutas públicas del gateway: `POST /api/auth/{register,login,refresh,logout}`;
  refresh comparte el límite de login.

- **El orden de rutas importa**: `/api/trades/*/messages` (chat) va antes de
  `/api/trades/**` (trade). Cualquier subruta nueva bajo `/api/trades` necesita su ruta
  propia antes del catch-all.
- `RateLimitFilter` (orden -2, antes del JWT) limita login/registro, checkout y subida de
  imágenes por IP + token; responde 429 con `Retry-After`. Usa `X-Real-IP` (lo escribe
  nginx) y, si falta, la última entrada de `X-Forwarded-For`.
- `POST /api/orders/checkout` acepta `Idempotency-Key`; el front la reutiliza entre
  reintentos y el índice único resuelve carreras. Si agregás cabeceras nuevas al front,
  sumalas a `CorsConfig.allowedHeaders`.
- Cada `SecurityConfig` permite `DispatcherType.ERROR` y `/error`; sin eso los errores
  reales se convierten en 401/500 opacos. No lo quites.

## Datos de prueba y Docker

- `db/seed.sql` reconstruye el catálogo demo y los usuarios `demo` (ADMIN), `bob`, `carol`,
  `dana`, todos con contraseña `password123`. **Borra** trueques, mensajes, publicaciones,
  catálogo y esos usuarios (no toca otras cuentas). No es una migración.
- Local: `psql -h localhost -U postgres -d tcg_db -f db/seed.sql`.
- Docker: `docker compose --env-file .env.local up -d --build` no siembra nada. Los datos
  demo se cargan aparte con `docker compose --env-file .env.local --profile seed run --rm seed`
  (el servicio `seed` está en profile y nunca corre con `up`). El frontend queda en
  `http://localhost:3000`, el gateway en `8080` y MinIO en `9000` (consola `9001`).
- La db del compose se publica en **5433** para no chocar con un PostgreSQL local en 5432.

## Frontend

- Los tokens de diseño están en `styles.css` (`@theme`). Reutilizá las clases existentes
  (`card-face`, `ticket`, `stamp`, `btn`, `field`) en vez de inventar estilos nuevos.
- Las cartas sin `imagen_url` muestran una placa grabada con el monograma del juego; no
  agregues placeholders de imágenes externas.
- Las imágenes subidas se redimensionan a 1200 px y se recomprimen a JPEG en el backend;
  en el front usá `loading="lazy"` y `decoding="async"` (ya están en `CardFace`,
  `Store` y `Cart`) para no saturar las grillas.
- Al proponer un trueque, el front excluye ofrecer la misma `carta.id` que se solicita
  (el backend también la rechaza).
- El checkout manda `Idempotency-Key` y conserva la clave si falla la red; no generes una
  clave nueva por reintento. `nginx.conf` sirve `index.html` con `no-cache` y los assets
  con hash como `immutable`: no cambies eso o los deploys quedan con bundles viejos.

## Verificación manual (gotchas)

- PowerShell 5.1: `curl.exe --data-binary '{"a":1}'` corrompe el JSON. Usá
  `Invoke-RestMethod -ContentType 'application/json'` o `fetch` desde Node.
- Chrome en Windows no baja de ~500 px de ancho: para QA móvil usá CDP
  `Emulation.setDeviceMetricsOverride`, no `--window-size`.
- En la DB el juego se llama `Pokemon` (sin tilde).
- Chat WS: STOMP crudo en `/ws`, header `Authorization: Bearer <token>` en `CONNECT`,
  `SUBSCRIBE /user/queue/trades/{id}`, `SEND /app/trades/{id}/messages`.
