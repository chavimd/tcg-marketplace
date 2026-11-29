# Plan de evolución — tcg-marketplace

> Documento de planificación. Decisiones tomadas con el usuario el 23/11/2026.
> Referencia visual de tienda: https://unsobremas.com/collections/pokemon-tcg

## Decisiones confirmadas
- **Sin saldo/pago por ahora** (futuro: blockchain o microservicio). No se usa `saldo_simulado`.
- **Boosters/packs solo de tienda** (no se tradear).
- **Tienda pública para ver**, compra requiere login.
- **Imágenes solo de cartas y productos**.
- **Reutilizar tablas V3** (Opción A): `ordenes`, `detalle_orden`, `producto_sellado_catalogo`.
- **Franquicias:** se seedean las comunes (Pokémon, Yu-Gi-Oh!, One Piece, MTG); CRUD admin a futuro.
- **Dashboard:** reportes día/semana/mes, gráficos pastel + barras/líneas. Librería: **Recharts**.
- **Cloudflare:** cuenta normal disponible; subida por URL por ahora, upload a R2 opcional cuando haya credenciales.

## Fase 0 — Estabilización (bugs)
- [x] Gateway `application.yml`: propiedad `server.error.include-message` (Boot 3.5.15).
- [x] Frontend `Rol`: `"CLIENTE" | "ADMIN"`.
- [x] FKs V1 auditadas: CASCADE/RESTRICT correctos; V3 reutilizada (Opción A).
- [x] `saldo_simulado` se deja en 0.00 y no se usa (sin pago por ahora).
- [ ] Verificar `npm run typecheck` (pendiente: sin node en este entorno).

## Fase 1 — Tienda de productos sellados por franquicia
- [x] Entidad `ProductoSelladoCatalogo` ampliada (V3).
- [x] `ProductoSelladoRepository` + `CatalogoService` (search/create/update/stock).
- [x] Controller `/api/products` + gateway route + security pública (GET).
- [x] Frontend `/tienda` con filtros por juego/tipo/idioma/búsqueda + grid.
- [x] Botón "Añadir al carrito" funcional.

## Fase 2 — Carrito y compras
- [x] Migración V4 `carrito`/`carrito_item`.
- [x] Entidades `Carrito`, `CarritoItem`, `Orden`, `DetalleOrden`.
- [x] `TiendaService` (get/add/update/remove/checkout/myOrders).
- [x] Controller `/api/cart`, `/api/orders/checkout`, `/api/orders/me`.
- [x] Frontend `/carrito` con cantidades, quitar, checkout, mensaje.

## Ciclo de compra completo
- [x] Checkout con dirección obligatoria, método de pago validado y notas.
- [x] Historial `/pedidos` con línea de estado (Pendiente → Pagada → Enviada).
- [x] El cliente puede cancelar su pedido pendiente; el stock vuelve a la tienda.
- [x] Admin: tabla de pedidos con acciones "Marcar pagada", "Marcar enviada" y "Cancelar".
- [x] Transiciones de estado validadas en `TiendaService` (sin retrocesos; enviada no se cancela).
- [x] Bloqueo `SELECT … FOR UPDATE` del producto durante checkout y cancelación.
- [x] Contador de artículos en el menú "Carrito".
- [x] CSV de órdenes con comprador, fecha, dirección y unidades.
- [x] Tests `TiendaServiceTests` (12): transiciones, devolución de stock, cancelación propia/ajena, checkout sin carrito o sin dirección, idempotencia y clave en blanco.

## Fase 4 — Panel admin + dashboard
- [x] Recharts añadido a package.json.
- [x] Endpoints admin: `/api/admin/metrics`, `/api/trades/admin`, `/api/auth/users`, `/api/orders/admin`.
- [x] Dashboard (órdenes, ingresos, trueques, pie por estado, top productos, usuarios).
- [x] Formulario "Nuevo producto sellado" en admin.
- [x] Exportación CSV de órdenes.

## Imágenes (MinIO local, compatible S3)
- [x] Imágenes servidas por URL; si falta `imagen_url` se muestra la placa grabada.
- [x] Subida directa desde admin (`POST /api/admin/images`, AWS SDK S3).
- [x] MinIO en `docker-compose` (`elestio/minio`, API 9000, consola 9001) con volumen `minio_data`.
- [x] `catalogo-service` crea el bucket y su política de lectura pública en la primera subida (`R2_PUBLIC_READ=true`).
- [x] Validación de tipo/tamaño (solo `image/*`, máx. 5 MB) y optimización a 1200 px + JPEG.
- [x] `loading="lazy"` y `decoding="async"` en `CardFace`, `Store` y `Cart`.
- [x] Prueba real: PNG 1600x1000 (152 KB) → JPEG 1200x750 (27 KB), servido con HTTP 200.
- [ ] Cloudflare R2 descartado: la cuenta no tiene R2 habilitado y el endpoint rechaza TLS.

## Fase 5 — Endurecimiento backend
- [x] Migración V6: `ordenes.idempotency_key` con índice único parcial `(comprador_id, idempotency_key)`.
- [x] Checkout idempotente: repetir `Idempotency-Key` devuelve la orden existente (`200`) sin descontar stock; la primera responde `201`.
- [x] Carreras simultáneas resueltas por el índice único + `buscarCheckout` con reintento corto.
- [x] Frontend: clave por intento en `useRef`, se conserva si la red falla y se limpia al confirmar.
- [x] `RateLimitFilter` en el gateway: login/registro 10, checkout 10, subida 20 por minuto e IP+token; `429` con `Retry-After`.
- [x] Límites configurables por `RATE_LIMIT_*`; `X-Real-IP` tiene prioridad sobre `X-Forwarded-For`.
- [x] `Idempotency-Key` agregado a los headers CORS permitidos.
- [x] `nginx.conf`: `index.html` con `no-cache` y assets con hash `immutable` (evita bundles viejos tras un deploy).
- [x] Tests nuevos: 3 de idempotencia (catálogo) y 4 de rate limit (gateway).

## Fase 6 — Paginación y vencimiento de trueques
- [x] Migración V7: estado `EXPIRADA` en el CHECK de `propuesta_trade` + índice parcial de pendientes por fecha.
- [x] `GET /api/trades`, `/api/trades/admin` y `/api/orders/admin` devuelven `Page<>` con `page`/`size` (1–100).
- [x] Filtro por `estado` en la base para los trueques; el front ya no filtra en memoria.
- [x] Trueques paginan ids y cargan el detalle después (evita el paginado en memoria de Hibernate con `EntityGraph`).
- [x] `GET /api/trades/admin/resumen`: conteo por estado para el dashboard.
- [x] `PropuestaExpirationJob`: cada hora marca `EXPIRADA` las `PENDIENTE` de más de 14 días (`TRADES_EXPIRACION_DIAS`/`TRADES_EXPIRACION_CRON`).
- [x] Frontend: filtros por estado del servidor, paginación en trueques y pedidos, CSV recorriendo todas las páginas.
- [x] Tests nuevos: 2 de expiración y 2 de paginación en `TradeServiceTests` (trade 11).

## Estado verificado (stack Docker)
- [x] `docker compose --env-file .env.local up -d --build` levanta 8 servicios (7 healthy + MinIO).
- [x] Seed con 4 juegos, 15 publicaciones, 17 productos sellados y trueque demo.
- [x] Login demo (`demo` / `password123`), tienda pública, carrito, checkout y dashboard.
- [x] Órdenes con `created_at` (migración V5) y métricas día/semana/mes.
- [x] Exportación CSV y gráficos Recharts con datos reales.
- [x] Compra real desde la UI: stock 37 → 35, orden creada con dirección y método de pago.
- [x] Historial `/pedidos`, cancelación del cliente y devolución de stock (35 → 37).
- [x] Admin: PENDIENTE → PAGADA → ENVIADA desde la tabla y rechazo de cancelar una enviada.
- [x] Idempotencia verificada por API: `201` + `200` con la misma orden y stock descontado una sola vez.
- [x] Carrera de 5 checkouts con la misma clave: una orden, un solo descuento de stock.
- [x] Rate limit verificado: 10 intentos → `401`, el 11.º → `429` con `Retry-After: 60`; login normal sigue en `200`.
- [x] Checkout real desde la UI envía `Idempotency-Key` (UUID guardado en la orden).
- [x] Tests: catálogo 19, gateway 11, trade 11, typecheck y build del frontend OK.
- Frontend: `http://localhost:3000` · Gateway: `http://localhost:8080`.

## Fase 1 — Tienda de productos sellados por franquicia
- Consolidar `producto_sellado_catalogo` (ya existe en V3): `juego_id` FK, nombre, descripción, precio, stock, imagen_url, activo, destacado, idioma.
- Endpoints `catalogo-service`: listado público filtrable por juego/categoría, detalle, CRUD admin + ajuste de stock.
- Frontend: página `/tienda`, filtros por franquicia y categoría (booster pack, box, ETB, tin, blister, deck), orden por precio, badge "Agotado", grid tipo unsobremas.

## Fase 2 — Carrito y compras (persistente en DB, ligero)
- Tablas: `carrito`, `carrito_item`, reutilizar `ordenes`/`detalle_orden`.
- Endpoints: agregar/quitar, ver carrito, checkout (crea orden, descuenta stock, vacía carrito).
- Frontend: icono carrito con contador (fetch on mount + on add, debounced), página `/carrito`, checkout, `/ordenes`.
- Sin saldo: checkout registra la orden sin pago real.

## Fase 3 — Cloudflare para imágenes
- Campo `imagen_url` ya existe; soportar URLs de CDN.
- Endpoint admin opcional de subida a R2 (S3-compatible) si env vars presentes; si no, pegar URL.
- Frontend: lazy loading de imágenes, tamaños consistentes.

## Fase 4 — Panel admin con dashboards
- Rutas protegidas por `ADMIN`.
- Endpoints de métricas: ventas totales/por período, trueques por estado, usuarios nuevos (día/semana/mes), top productos.
- Frontend: dashboard con Recharts (pastel + barras/líneas), tabla de gestión de productos.

## Fase 5 — QA y verificación
- Tests unitarios (Mockito) de nuevos servicios.
- `npm run typecheck` + `npm run build`.
- Docker build + smoke test con seed.

## Preguntas abiertas restantes
1. ¿Tenés credenciales de Cloudflare R2 (bucket + API token) o empezamos solo con URLs?
2. ¿El dashboard necesita exportar reportes (CSV/PDF) o solo visualización?
3. ¿Paginación: cuántos productos por página (ej. 24)?
4. ¿Idioma de productos: el filtro por idioma (ES/EN/JP/KR) como en la tienda de referencia?