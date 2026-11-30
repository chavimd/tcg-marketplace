# Black Deck TCG (BD) — mercado de intercambios

Marketplace de cartas coleccionables de varias franquicias (Pokémon, Yu-Gi-Oh!, Magic…),
centrado en **intercambios entre usuarios** (carta por carta, sin precio de venta: el
dinero, si lo hay, se acuerda por chat fuera de la app). Incluye además una **tienda de
productos sellados** con carrito y pedidos. No hay pago real ni saldo: los pedidos son
un registro de intención y el valor de una carta es solo de **referencia**.

El backend son cinco microservicios Spring Boot que comparten una única base PostgreSQL
(`tcg_db`). Cada servicio es independiente y se comunica a través del gateway.

## Requisitos

- Java 21
- PostgreSQL 16 (base `tcg_db`)
- Un `JWT_SECRET` de al menos 32 bytes, idéntico en todos los servicios

## Servicios

| Servicio | Puerto | Responsabilidad |
|---|---:|---|
| `api-gateway` | 8080 | Punto de entrada HTTP y WebSocket, validación de JWT |
| `catalogo-service` | 8081 | Juegos, catálogo de cartas, publicaciones, inventario, tienda, carrito, pedidos y subida de imágenes |
| `auth-service` | 8082 | Registro, login, JWT y **dueño de las migraciones Flyway** |
| `trade-service` | 8083 | Propuestas de intercambio y transferencia de stock |
| `chat-service` | 8084 | Historial y mensajería STOMP de cada trueque |
| `minio` (Docker) | 9000 / 9001 | Almacenamiento de imágenes compatible S3 (API / consola) |

`frontend/` es la aplicación web (React + Vite) que consume el gateway. Interfaz en
español: catálogo, colección, propuestas, chat, tienda, carrito y pedidos.

## Base de datos

Base: `tcg_db`. El esquema lo controla **Flyway** desde `auth-service`:

| Migración | Contenido |
|---|---|
| `V1__esquema_inicial.sql` | Esquema base (`usuarios`, `juegos_tcg`, `cartas_catalogo`, `publicacion_inventario`, `propuesta_trade`, `item_trade`, `mensaje_chat`, …) |
| `V2__ajustes_trueques.sql` | Elimina `cartas`, añade `item_trade.cantidad`, elimina el saldo del trueque y valida estados |
| `V3__tienda_y_ordenes.sql` | Productos sellados (`producto_sellado_catalogo`), `ordenes` y `detalle_orden` |
| `V4__carrito.sql` | Carrito persistente por usuario (`carrito`, `carrito_item`) |
| `V5__ordenes_created_at.sql` | `ordenes.created_at` para métricas por día/semana/mes |
| `V6__ordenes_idempotencia.sql` | `ordenes.idempotency_key` con índice único parcial por comprador |
| `V7__propuestas_expiradas.sql` | Estado `EXPIRADA` para trueques vencidos e índice parcial de pendientes |
| `V8__refresh_tokens.sql` | `refresh_tokens` (hash SHA-256, vencimiento, revocación) para sesiones renovables |

Los demás servicios arrancan con `ddl-auto: validate`: **nunca crean ni modifican tablas**.
Para reconstruir la base desde cero basta con crear una base vacía y arrancar `auth-service`.

### Estados y convenciones

- `propuesta_trade.estado`: `PENDIENTE`, `ACEPTADA`, `RECHAZADA`, `CANCELADA`, `EXPIRADA`
  (`EXPIRADA` la pone un job: una propuesta sin respuesta vence a los 14 días)
- `item_trade.rol_item`: `OFERTA`, `SOLICITUD`
- `publicacion_inventario.estado_publicacion`: `DISPONIBLE`, `RESERVADA`, `OCULTA`
- `publicacion_inventario.precio_unitario` debe ser **mayor que 0**
- Cada línea de trueque tiene `cantidad` (entero positivo)
- `ordenes.estado`: `PENDIENTE → PAGADA → ENVIADA`; `PENDIENTE`/`PAGADA` pueden pasar a
  `CANCELADA`, que es final. El cliente cancela solo pedidos `PENDIENTE`; el admin
  avanza o cancela desde su panel. Cancelar devuelve el stock del producto.
- Al aceptar un trueque, una publicación que queda con stock 0 pasa a `OCULTA` (no se
  borra, porque `item_trade` la referencia y se perdería el historial).
- `ordenes.idempotency_key` es opcional; si está presente, el par
  `(comprador_id, idempotency_key)` es único y un reintento devuelve la misma orden.

## Configuración

Todas las variables son opcionales en desarrollo, pero se recomienda usar un `.env.local`
(ignorado por Git) con:

| Variable | Ejemplo |
|---|---|
| `DB_HOST` | `localhost` |
| `DB_PORT` | `5432` |
| `DB_NAME` | `tcg_db` |
| `DB_USERNAME` | `postgres` |
| `DB_PASSWORD` | tu contraseña |
| `JWT_SECRET` | cadena aleatoria de 32+ bytes |
| `JWT_EXPIRATION_SECONDS` | `900` (access token de 15 min) |
| `JWT_REFRESH_EXPIRATION_SECONDS` | `604800` (refresh token de 7 días) |
| `FRONTEND_ORIGINS` | `http://localhost:5500,http://localhost:5173` |
| `WEBSOCKET_ALLOWED_ORIGINS` | mismos orígenes |
| `STORAGE_ENDPOINT` | `http://localhost:9000` (MinIO local) |
| `STORAGE_BUCKET` | `tcg-marketplace` |
| `STORAGE_ACCESS_KEY` | `minioadmin` |
| `STORAGE_SECRET_KEY` | `minioadmin` |
| `STORAGE_REGION` | `us-east-1` |
| `STORAGE_PUBLIC_READ` | `true` para servir imágenes sin firma |
| `STORAGE_PUBLIC_BASE_URL` | `http://localhost:9000/tcg-marketplace` |
| `RATE_LIMIT_ENABLED` | `true` (por defecto) |
| `RATE_LIMIT_LOGIN` | `10` intentos de login/registro por minuto y cliente |
| `RATE_LIMIT_CHECKOUT` | `10` checkouts por minuto y cliente |
| `RATE_LIMIT_UPLOAD` | `20` subidas de imagen por minuto y cliente |
| `TRADES_EXPIRACION_DIAS` | `14` días antes de marcar `EXPIRADA` una propuesta `PENDIENTE` |
| `TRADES_EXPIRACION_CRON` | `0 0 * * * *` (cada hora); `-` desactiva el job |

Las imágenes se guardan en **MinIO**, que corre en tu propio Docker: no hay servicios
externos ni de pago. Al subirlas se redimensionan a 1200 px y se recomprimen a JPEG, así
que pesan decenas de KB. El código usa el protocolo S3 estándar: para otro proveedor
compatible basta cambiar las variables `STORAGE_*`. Si `STORAGE_ENDPOINT` está vacío, el
admin puede cargar imágenes por URL manual.

## Arranque local

Carga las variables y arranca cada servicio en su propia terminal:

```powershell
Get-Content .env.local | ForEach-Object {
    if ($_ -match '^\s*([^#=]+)=(.*)$') { Set-Item -Path "env:$($matches[1].Trim())" -Value $matches[2].Trim() }
}

# una terminal por servicio
.\mvnw.cmd spring-boot:run   # ejecutado dentro de cada carpeta
```

Comprueba el estado con `GET http://localhost:<puerto>/actuator/health`.

## Frontend

`frontend/` es una SPA con **React 19 + Vite + TypeScript + Tailwind CSS v4**.
Vite hace proxy de `/api` y `/ws` hacia `localhost:8080`, así que en desarrollo no hace
falta configurar CORS ni URLs absolutas.

```powershell
cd frontend
npm install
npm run dev      # http://localhost:5173
npm run build    # typecheck + build de producción
```

Variables opcionales (`.env.local` en `frontend/`):

| Variable | Uso |
|---|---|
| `VITE_API_BASE_URL` | URL absoluta del gateway si el front se sirve aparte |
| `VITE_WS_URL` | URL `ws(s)://` del chat si no se usa el proxy |

Rutas principales: `/` (inicio), `/catalogo`, `/catalogo/:id`, `/tienda`, `/carrito`,
`/pedidos`, `/cuenta`, `/entrar`, `/registro`, `/coleccion`, `/trueques`,
`/trueques/nuevo?publicacion=<id>`, `/trueques/:id` y `/admin` (solo ADMIN). El chat del
trueque se abre por STOMP contra `/ws`.

Criterios de interfaz: el valor de una carta se muestra siempre como **valor de
referencia**; no hay precios de venta en el intercambio ni saldo. Las imágenes se cargan
con `loading="lazy"`, se redimensionan a 1200 px y se recomprimen a JPEG al subirlas.

## Endpoints

### Autenticación

- `POST /api/auth/register` — público; devuelve `accessToken` + `refreshToken`
- `POST /api/auth/login` — público; ídem
- `POST /api/auth/refresh` — público; `{"refreshToken":"…"}`. Rota el token (un solo uso) y devuelve un par nuevo
- `POST /api/auth/logout` — público; `{"refreshToken":"…"}`. Revoca ese refresh (idempotente)
- `GET /api/auth/me` — requiere token
- `PATCH /api/auth/me/password` — `{"currentPassword":"…","newPassword":"…"}`; revoca todas las sesiones
- `GET /api/auth/users` — ADMIN

El access token dura 15 minutos; el front lo renueva solo con el refresh token cuando
recibe un `401`.

### Catálogo y publicaciones

- `GET /api/games` — público
- `POST /api/games` — ADMIN
- `GET /api/cards?game=&rarity=&q=&page=&size=` — público
- `GET /api/cards/{id}` — público
- `POST /api/cards` — ADMIN
- `GET /api/publications?game=&rarity=&q=` — público; con token excluye tus propias publicaciones
- `GET /api/publications/{id}` — público
- `GET /api/inventory/me` — mis publicaciones
- `POST /api/inventory/grants` — ADMIN; asigna cartas a un usuario
- `PATCH /api/inventory/{id}/status` — `{"estado":"DISPONIBLE"}` o `{"estado":"OCULTA"}`

### Tienda, carrito y pedidos

- `GET /api/products?game=&q=&page=` — público; catálogo de productos sellados
- `GET /api/products/{id}` — público
- `POST /api/products` / `PATCH /api/products/{id}` — ADMIN
- `GET /api/cart` — carrito del usuario
- `POST /api/cart/items` — `{"productId":9,"quantity":1}`
- `PATCH /api/cart/items/{id}` — actualizar cantidad
- `DELETE /api/cart/items/{id}` — quitar
- `POST /api/orders/checkout` — `{"direccionEnvio":"…","metodoPago":"QR_BOLIVIA|TRANSFERENCIA|CONTRAENTREGA","notas":"…"}`; la dirección es obligatoria. Acepta `Idempotency-Key` (UUID): repetir la clave devuelve la misma orden con `200` en vez de crear otra (la primera responde `201`).
- `GET /api/orders/me?page=0&size=10` — historial propio, paginado, de más nuevo a más viejo
- `PATCH /api/orders/{id}/cancel` — el cliente cancela su pedido `PENDIENTE`
- `GET /api/orders/admin?page=0&size=20` / `PATCH /api/orders/{id}/status` — ADMIN; el listado
  devuelve una página (`content`, `totalElements`, `totalPages`), de más nuevo a más viejo
- `POST /api/admin/images` — ADMIN; `multipart/form-data` con `file` y `folder`; valida tipo/tamaño, redimensiona y sube a MinIO/S3
- `GET /api/admin/metrics` — ADMIN; órdenes, ingresos, trueques y top productos

### Trueques

- `POST /api/trades` — crear propuesta
- `GET /api/trades?page=0&size=10&estado=PENDIENTE` — bandeja del usuario, paginada;
  `estado` es opcional y filtra en la base
- `GET /api/trades/admin?page=&size=&estado=` — ADMIN; todas las propuestas
- `GET /api/trades/admin/resumen` — ADMIN; conteo por estado para el dashboard
- `GET /api/trades/{id}` — detalle (solo participantes)
- `POST /api/trades/{id}/accept` — solo el receptor
- `POST /api/trades/{id}/reject` — solo el receptor
- `POST /api/trades/{id}/cancel` — solo el emisor

Ejemplo de propuesta:

```json
{
  "receptorUsername": "bob",
  "ofertas": [{ "publicacionId": 12, "cantidad": 1 }],
  "solicitudes": [{ "publicacionId": 27, "cantidad": 2 }]
}
```

Al aceptar, el servicio bloquea las publicaciones implicadas (`SELECT … FOR UPDATE`),
valida dueño, estado `DISPONIBLE` y stock, descuenta las unidades ofrecidas y las suma a la
publicación del receptor (creándola si no existe). Todo ocurre en una sola transacción.

### Chat

- `GET /api/trades/{id}/messages` — historial; solo participantes
- WebSocket `/ws`
  - `CONNECT` con cabecera `Authorization: Bearer <token>`
  - `SEND /app/trades/{id}/messages` con `{"content":"..."}`
  - `SUBSCRIBE /user/queue/trades/{id}`

Cada mensaje se guarda en `mensaje_chat` antes de emitirse, por lo que el historial
sobrevive a reconexiones.

## Pruebas

```powershell
.\mvnw.cmd test    # dentro de cada servicio
```

| Servicio | Tests |
|---|---:|
| `auth-service` | 13 |
| `catalogo-service` | 27 (6 de integración) |
| `trade-service` | 14 (3 de integración) |
| `chat-service` | 3 |
| `api-gateway` | 11 |

Los tests de integración (`integracion/*IntegrationTests`) levantan PostgreSQL 16 con
**Testcontainers** y crean el esquema con las mismas migraciones Flyway de `auth-service`,
así que validan las entidades contra la base real, los bloqueos `SELECT … FOR UPDATE`
(dos compradores por la última unidad, dos trueques por la misma carta) y la idempotencia
del checkout. Necesitan **Docker Desktop** prendido; sin Docker se saltan solos.

## Límites y protección

El gateway aplica una ventana fija de un minuto en memoria por cliente (IP + token):
login/registro 10, checkout 10 y subida de imágenes 20. Al superarla responde `429` con
`Retry-After`. Se configura con `RATE_LIMIT_*` y se puede desactivar con
`RATE_LIMIT_ENABLED=false`.

El checkout es idempotente: el front genera un `Idempotency-Key` por intento y lo
conserva si la red falla, así un reintento no duplica la orden ni descuenta stock dos
veces. Dos peticiones simultáneas con la misma clave devuelven la misma orden.

## Paginación y vencimiento

Los listados que crecen (`/api/trades`, `/api/trades/admin`, `/api/orders/admin`,
`/api/orders/me`) devuelven
una página de Spring (`content`, `totalElements`, `totalPages`, `number`, `size`) con
`page` desde 0 y `size` entre 1 y 100. Los trueques se paginan primero por ids y luego se
carga el detalle: paginar con `EntityGraph` sobre `items` haría que Hibernate traiga todo
en memoria.

`trade-service` corre un job cada hora que pasa a `EXPIRADA` las propuestas `PENDIENTE`
con más de `TRADES_EXPIRACION_DIAS` días. No toca stock: una propuesta pendiente no
reserva inventario.

## Datos de demostración

`db/seed.sql` crea usuarios, publicaciones y un trueque pendiente de ejemplo.
Es un reset de demo, **no** una migración: borra publicaciones, trueques, mensajes y los
usuarios sembrados (no toca otras cuentas). **No borra el catálogo de cartas**: si ya
importaste las cartas reales, se conservan.

## Catálogo de cartas reales

El servicio `catalogo` descarga datos abiertos (Pokémon: PokemonTCG/pokemon-tcg-data en GitHub;
Yu-Gi-Oh!: YGOPRODeck; Magic: Scryfall) y los carga en PostgreSQL. Necesita internet, es
repetible (no borra nada ni duplica) y guarda lo descargado en `db/catalogo/data/`
(ignorado por git). Las imágenes se muestran desde el enlace original de cada fuente.

```powershell
docker compose --env-file .env.local up -d --build
docker compose --env-file .env.local --profile catalogo run --rm --build catalogo todos
# o un solo juego: ... catalogo pokemon | yugioh | magic     (--refrescar vuelve a descargar)
```

Orden recomendado en una instalación nueva: `up`, luego `catalogo`, luego el `seed` de demo.

| Usuario | Contraseña | Rol |
|---|---|---|
| `admin` | `admin` | ADMIN |
| `bob` | `password123` | CLIENTE |
| `carol` | `password123` | CLIENTE |
| `dana` | `password123` | CLIENTE |

```powershell
psql -h localhost -U postgres -d tcg_db -f db/seed.sql
```

## Docker Compose

Levanta PostgreSQL 16, MinIO, los cinco servicios, el frontend en nginx y un servicio
`seed` de una sola ejecución. Requiere `.env.local` en la raíz.

```powershell
docker compose --env-file .env.local up -d --build
docker compose --env-file .env.local --profile catalogo run --rm --build catalogo todos   # cartas reales
docker compose --env-file .env.local --profile seed run --rm seed   # datos demo
```

- Frontend: `http://localhost:3000`
- Gateway: `http://localhost:8080`
- PostgreSQL: `localhost:5433` (para no chocar con el PostgreSQL local)
- MinIO: `http://localhost:9000` (consola en `http://localhost:9001`, usuario/clave de `STORAGE_ACCESS_KEY`/`STORAGE_SECRET_KEY`, por defecto `minioadmin`)
- Los servicios `seed` y `catalogo` no corren con `up`; hay que invocarlos explícitamente.

## Llevar el proyecto a otra PC (demo sin internet)

El repositorio no incluye `.env.local` (claves) ni los datos de la base. Para mostrar la
app idéntica en otro equipo:

**En tu PC (una vez):**

```powershell
docker compose --env-file .env.local exec -T db sh -c 'pg_dump -Fc --no-owner -U $POSTGRES_USER -d $POSTGRES_DB -f /tmp/bd.dump'
New-Item -ItemType Directory -Force respaldo | Out-Null
docker compose --env-file .env.local cp db:/tmp/bd.dump respaldo/bd.dump
```

Copia en un USB: la carpeta `respaldo/` (cartas, usuarios y publicaciones; la carpeta
está en `.gitignore`) y tu `.env.local`.

**En el equipo de destino** (Docker Desktop, Git):

```powershell
git clone https://github.com/chavimd/tcg-marketplace.git; cd tcg-marketplace
# copia aquí .env.local y la carpeta respaldo/
docker compose --env-file .env.local up -d db
docker compose --env-file .env.local cp respaldo/bd.dump db:/tmp/bd.dump
docker compose --env-file .env.local exec -T db sh -c 'pg_restore --clean --if-exists --no-owner -U $POSTGRES_USER -d $POSTGRES_DB /tmp/bd.dump'
docker compose --env-file .env.local up -d --build
```

Abre `http://localhost:3000`. La primera construcción descarga imágenes base y
dependencias (necesita internet; hazla antes de la presentación). Las imágenes de
Yu-Gi-Oh! se cargan desde internet; sin red esas cartas salen sin foto.

## Estado del proyecto

- [x] Fase 1: backend adaptado al esquema `tcg_db`, trueques completos y chat persistido
- [x] Fase 2: frontend React con catálogo, colección, trueques y chat en vivo
- [x] Fase 3: tienda de productos sellados, carrito persistente y pedidos con estados
- [x] Fase 4: panel admin con dashboard (métricas, gráficos, CSV) y alta de productos
- [x] Imágenes: subida al admin, optimización a 1200 px/JPEG y MinIO local (S3)
- [x] Datos de ejemplo (juegos, cartas y usuarios de demostración)
- [x] Docker Compose (PostgreSQL, MinIO, servicios, frontend)
- [x] Publicación en GitHub
- [x] Sesiones con refresh token (rotación y revocación) y cambio de contraseña
- [x] Imágenes solo en MinIO propio (sin Cloudflare)
- [x] Historial de pedidos paginado
- [x] Tests de integración con PostgreSQL real (Testcontainers)
