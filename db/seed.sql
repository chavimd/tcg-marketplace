-- ============================================================================
-- Datos de demostración de Black Deck TCG.
--
-- Este script NO es una migración Flyway. Es un reset de la base para demo:
-- borra trueques, mensajes y publicaciones, y los usuarios sembrados, y vuelve a
-- crear datos de ejemplo. NO toca el catálogo de cartas: si ya importaste las cartas
-- reales (servicio `catalogo` de docker compose), se conservan; las cartas de
-- demostración se añaden o actualizan sin duplicarse.
--
--   psql -h localhost -U postgres -d tcg_db -f db/seed.sql
--
-- Usuarios demo:
--   admin -> ADMIN    (contraseña: admin)
--   resto -> CLIENTE  (contraseña: password123)
-- ============================================================================

SET client_encoding = 'UTF8';

BEGIN;

-- CASCADE solo alcanza a lo que depende de estas tablas (p. ej. detalle_orden); el catálogo queda intacto.
TRUNCATE TABLE mensaje_chat, item_trade, propuesta_trade, publicacion_inventario
    RESTART IDENTITY CASCADE;

DELETE FROM usuarios WHERE username IN ('admin', 'demo', 'bob', 'carol', 'dana');

-- Hashes BCrypt: "admin" para admin y "password123" para los clientes.
INSERT INTO usuarios (username, email, password_hash, rol) VALUES
    ('admin', 'admin@example.com',
     '$2a$10$zwTnxftMZBOZgGDe2rXExesdzTn.Dvu11dbMJ7uGAwsE4w1JVSaBW', 'ADMIN'),
    ('bob',   'bob@example.com',
     '$2a$10$aF5GEsnCLlHVzvsoT9y94uUrYIMcueCX2Y1429sKfbiFXa7RRcBzO', 'CLIENTE'),
    ('carol', 'carol@example.com',
     '$2a$10$aF5GEsnCLlHVzvsoT9y94uUrYIMcueCX2Y1429sKfbiFXa7RRcBzO', 'CLIENTE'),
    ('dana',  'dana@example.com',
     '$2a$10$aF5GEsnCLlHVzvsoT9y94uUrYIMcueCX2Y1429sKfbiFXa7RRcBzO', 'CLIENTE')
ON CONFLICT (username) DO UPDATE SET
    email = EXCLUDED.email,
    password_hash = EXCLUDED.password_hash,
    rol = EXCLUDED.rol;

INSERT INTO juegos_tcg (nombre, descripcion) VALUES
    ('Pokemon', 'Cartas coleccionables de Pokemon. Desde Base Set hasta las ilustraciones alternativas más buscadas.'),
    ('Yu-Gi-Oh!', 'Duelos, monstruos icónicos y rarezas clásicas de Konami.'),
    ('Magic', 'El juego de cartas coleccionables original: tierras, hechizos y planeswalkers.'),
    ('One Piece', 'Cartas del anime de Eiichiro Oda: tripulaciones, frutas del diablo y lideres.')
ON CONFLICT (nombre) DO UPDATE SET descripcion = EXCLUDED.descripcion;

INSERT INTO cartas_catalogo
    (juego_id, nombre, numero_set, set_nombre, rareza, tipo, color, texto_carta)
SELECT j.id, v.nombre, v.numero_set, v.set_nombre, v.rareza, v.tipo, v.color, v.texto_carta
FROM (VALUES
    -- Pokemon
    ('Pokemon', 'Charizard', '4/102', 'Base Set', 'Holo Rare', 'Fire', 'Rojo',
     'Ataca con Lanzallamas y arrasa el banquillo rival.'),
    ('Pokemon', 'Blastoise', '2/102', 'Base Set', 'Holo Rare', 'Water', 'Azul',
     'Cañones de agua a presión sobre el tablero.'),
    ('Pokemon', 'Pikachu', '58/102', 'Base Set', 'Common', 'Lightning', 'Amarillo',
     'El ratón eléctrico más reconocible del juego.'),
    ('Pokemon', 'Mewtwo', '10/102', 'Base Set', 'Holo Rare', 'Psychic', 'Morado',
     'Poder psíquico puro, sin evolución.'),
    ('Pokemon', 'Umbreon VMAX', '215/203', 'Evolving Skies', 'Secret Rare', 'Darkness', 'Negro',
     'Ilustración alternativa muy perseguida por coleccionistas.'),
    ('Pokemon', 'Rayquaza VMAX', '218/203', 'Evolving Skies', 'Secret Rare', 'Dragon', 'Verde',
     'Dragón legendario en su versión más codiciada.'),

    -- Yu-Gi-Oh!
    ('Yu-Gi-Oh!', 'Blue-Eyes White Dragon', 'LOB-001', 'Legend of Blue Eyes', 'Ultra Rare', 'Dragon', 'Blanco',
     'El dragón blanco de ojos azules, icono del juego.'),
    ('Yu-Gi-Oh!', 'Dark Magician', 'LOB-005', 'Legend of Blue Eyes', 'Ultra Rare', 'Spellcaster', 'Morado',
     'El mago definitivo en ataque y defensa.'),
    ('Yu-Gi-Oh!', 'Red-Eyes Black Dragon', 'LOB-070', 'Legend of Blue Eyes', 'Ultra Rare', 'Dragon', 'Negro',
     'Un dragón agresivo con mucho potencial.'),
    ('Yu-Gi-Oh!', 'Exodia the Forbidden One', 'LOB-124', 'Legend of Blue Eyes', 'Ultra Rare', 'Spellcaster', 'Dorado',
     'Una de las cinco piezas prohibidas.'),
    ('Yu-Gi-Oh!', 'Dark Magician Girl', 'MFC-000', 'Magician''s Force', 'Secret Rare', 'Spellcaster', 'Rosa',
     'Aprende de cada mago oscuro en el cementerio.'),
    ('Yu-Gi-Oh!', 'Elemental HERO Neos', 'POTD-EN001', 'Power of the Duelist', 'Super Rare', 'Warrior', 'Blanco',
     'Héroe elemental que llega desde el espacio.'),

    -- Magic
    ('Magic', 'Black Lotus', '232', 'Alpha', 'Mythic Rare', 'Artifact', 'Incoloro',
     'La carta más famosa del juego. Valor de referencia, no venta.'),
    ('Magic', 'Lightning Bolt', '161', 'Alpha', 'Common', 'Instant', 'Rojo',
     'Tres daños por un maná rojo.'),
    ('Magic', 'Counterspell', '54', 'Alpha', 'Common', 'Instant', 'Azul',
     'Contrarresta el hechizo objetivo.'),
    ('Magic', 'Shivan Dragon', '171', 'Alpha', 'Rare', 'Creature', 'Rojo',
     'Dragón clásico con vuelo y crecimiento de fuerza.'),
    ('Magic', 'Ragavan, Nimble Pilferer', '138', 'Modern Horizons 2', 'Mythic Rare', 'Creature', 'Rojo',
     'Mono travieso que acelera el maná.'),
    ('Magic', 'Wrenn and Six', '217', 'Modern Horizons', 'Mythic Rare', 'Planeswalker', 'Verde',
     'Planeswalker de dos manás con retorno de tierras.')
) AS v(juego, nombre, numero_set, set_nombre, rareza, tipo, color, texto_carta)
JOIN juegos_tcg j ON j.nombre = v.juego
ON CONFLICT (juego_id, numero_set, nombre) DO UPDATE SET
    set_nombre = EXCLUDED.set_nombre,
    rareza = EXCLUDED.rareza,
    tipo = EXCLUDED.tipo,
    color = EXCLUDED.color,
    texto_carta = EXCLUDED.texto_carta;

-- Si el catálogo real ya está cargado, las cartas de demostración toman la imagen de su equivalente.
UPDATE cartas_catalogo d SET imagen_url = i.imagen_url
FROM cartas_catalogo i
WHERE d.imagen_url IS NULL AND i.imagen_url IS NOT NULL AND d.juego_id = i.juego_id AND d.id <> i.id
  AND lower(i.nombre) = lower(d.nombre);

-- Inventario público. Los precios son "valor de referencia" para el trueque.
INSERT INTO publicacion_inventario
    (usuario_id, carta_id, tipo_item, estado_conservacion, precio_unitario, stock, estado_publicacion)
SELECT u.id, c.id, 'CARTA', v.estado_conservacion, v.precio, v.stock, v.estado
FROM (VALUES
    ('bob',   'Charizard',              '4/102',   'Base Set',           'Near Mint',     2400.00, 1, 'DISPONIBLE'),
    ('bob',   'Pikachu',                '58/102',  'Base Set',           'Lightly Played', 180.00, 3, 'DISPONIBLE'),
    ('bob',   'Blastoise',              '2/102',   'Base Set',           'Near Mint',     1450.00, 1, 'DISPONIBLE'),
    ('bob',   'Black Lotus',            '232',     'Alpha',              'Played',      690000.00, 1, 'DISPONIBLE'),

    ('carol', 'Umbreon VMAX',           '215/203', 'Evolving Skies',     'Near Mint',     5500.00, 1, 'DISPONIBLE'),
    ('carol', 'Rayquaza VMAX',          '218/203', 'Evolving Skies',     'Near Mint',     3800.00, 1, 'DISPONIBLE'),
    ('carol', 'Dark Magician',          'LOB-005', 'Legend of Blue Eyes','Near Mint',      700.00, 2, 'DISPONIBLE'),
    ('carol', 'Blue-Eyes White Dragon', 'LOB-001', 'Legend of Blue Eyes','Lightly Played', 950.00, 1, 'DISPONIBLE'),

    ('dana',  'Dark Magician Girl',     'MFC-000', 'Magician''s Force',  'Near Mint',     2200.00, 1, 'DISPONIBLE'),
    ('dana',  'Exodia the Forbidden One','LOB-124','Legend of Blue Eyes','Played',         850.00, 1, 'DISPONIBLE'),
    ('dana',  'Ragavan, Nimble Pilferer','138',    'Modern Horizons 2',  'Near Mint',      600.00, 2, 'DISPONIBLE'),
    ('dana',  'Wrenn and Six',          '217',     'Modern Horizons',    'Near Mint',      750.00, 1, 'DISPONIBLE'),
    ('dana',  'Mewtwo',                 '10/102',  'Base Set',           'Near Mint',     1000.00, 1, 'DISPONIBLE'),

    ('admin', 'Lightning Bolt',         '161',     'Alpha',              'Near Mint',     3200.00, 4, 'DISPONIBLE'),
    ('admin', 'Counterspell',           '54',      'Alpha',              'Lightly Played', 1200.00, 6, 'OCULTA')
) AS v(username, nombre, numero_set, set_nombre, estado_conservacion, precio, stock, estado)
JOIN usuarios u ON u.username = v.username
JOIN cartas_catalogo c
    ON c.nombre = v.nombre AND c.numero_set = v.numero_set AND c.set_nombre = v.set_nombre;

-- Productos sellados de la tienda (no son intercambiables, solo compra).
INSERT INTO producto_sellado_catalogo
    (juego_id, nombre, tipo_producto, set_coleccion, precio_referencia, descripcion, idioma, stock, destacado, activo)
SELECT j.id, v.nombre, v.tipo, v.set_coleccion, v.precio, v.descripcion, v.idioma, v.stock, v.destacado, true
FROM (VALUES
    ('Pokemon', 'Scarlet & Violet 151 Booster Bundle', 'BUNDLE', 'Scarlet & Violet 151', 780.00,
     'Seis sobres de la colección 151 con los Pokemon originales.', 'ES', 12, true),
    ('Pokemon', 'Evolving Skies Booster Box', 'BOOSTER_BOX', 'Evolving Skies', 4200.00,
     'Caja sellada de 36 sobres. La expansión de los Eeveelutions.', 'EN', 4, true),
    ('Pokemon', 'Paldean Fates Booster Bundle', 'BUNDLE', 'Paldean Fates', 650.00,
     'Bundle de seis sobres con brillos y ex especiales.', 'ES', 10, false),
    ('Pokemon', 'Crown Zenith Elite Trainer Box', 'MYSTERY_BOX', 'Crown Zenith', 1250.00,
     'ETB con diez sobres, dados, fundas y accesorios.', 'ES', 6, false),
    ('Pokemon', 'VSTAR Universe Booster Box', 'BOOSTER_BOX', 'VSTAR Universe', 3900.00,
     'Caja japonesa de 20 sobres con arte exclusivo.', 'JP', 3, true),

    ('Yu-Gi-Oh!', '25th Anniversary Rarity Collection Booster', 'SOBRE', 'Rarity Collection', 180.00,
     'Sobre con rarezas coleccionistas del 25 aniversario.', 'EN', 40, true),
    ('Yu-Gi-Oh!', 'Legend of Blue Eyes Booster Box', 'BOOSTER_BOX', 'Legend of Blue Eyes', 5600.00,
     'Caja de 24 sobres del set inaugural, reimpresión.', 'EN', 2, true),
    ('Yu-Gi-Oh!', 'Maze of Memories Booster Box', 'BOOSTER_BOX', 'Maze of Memories', 2800.00,
     'Caja de 24 sobres con soporte para mazos clásicos.', 'ES', 5, false),
    ('Yu-Gi-Oh!', 'Speed Duel Starter Deck', 'BUNDLE', 'Speed Duel', 420.00,
     'Dos mazos listos para jugar con cartas promocionales.', 'ES', 8, false),

    ('Magic', 'Modern Horizons 3 Play Booster Box', 'BOOSTER_BOX', 'Modern Horizons 3', 6800.00,
     'Caja de 30 sobres de la expansión más potente del año.', 'EN', 3, true),
    ('Magic', 'Foundations Play Booster', 'SOBRE', 'Foundations', 95.00,
     'Sobre individual de la colección base de Magic.', 'ES', 60, false),
    ('Magic', 'Bloomburrow Collector Booster', 'SOBRE', 'Bloomburrow', 320.00,
     'Sobre coleccionista con arte alternativo y foil garantizado.', 'EN', 15, true),
    ('Magic', 'Lord of the Rings Bundle', 'BUNDLE', 'The Lord of the Rings', 900.00,
     'Bundle con ocho sobres y accesorios temáticos.', 'ES', 7, false),

    ('One Piece', 'Romance Dawn Booster Box', 'BOOSTER_BOX', 'Romance Dawn', 3400.00,
     'Caja de 24 sobres de la primera expansión de One Piece.', 'EN', 5, true),
    ('One Piece', 'Paramount War Booster Box', 'BOOSTER_BOX', 'Paramount War', 3600.00,
     'Caja de 24 sobres centrada en la guerra de Marineford.', 'EN', 4, true),
    ('One Piece', '500 Years in the Future Booster', 'SOBRE', '500 Years in the Future', 140.00,
     'Sobre individual con lideres y personajes del futuro.', 'ES', 50, false),
    ('One Piece', 'Starter Deck Luffy', 'BUNDLE', 'Starter Deck', 380.00,
     'Mazo inicial de Monkey D. Luffy listo para jugar.', 'ES', 10, false)
) AS v(juego, nombre, tipo, set_coleccion, precio, descripcion, idioma, stock, destacado)
JOIN juegos_tcg j ON j.nombre = v.juego
ON CONFLICT (juego_id, nombre) DO UPDATE SET
    tipo_producto = EXCLUDED.tipo_producto,
    set_coleccion = EXCLUDED.set_coleccion,
    precio_referencia = EXCLUDED.precio_referencia,
    descripcion = EXCLUDED.descripcion,
    idioma = EXCLUDED.idioma,
    stock = EXCLUDED.stock,
    destacado = EXCLUDED.destacado,
    activo = true;

-- Un trueque pendiente de ejemplo: bob ofrece un Pikachu por el Dark Magician de carol.
INSERT INTO propuesta_trade (usuario_emisor_id, usuario_receptor_id, estado, created_at)
SELECT e.id, r.id, 'PENDIENTE', now() - interval '2 hours'
FROM usuarios e, usuarios r
WHERE e.username = 'bob' AND r.username = 'carol';

INSERT INTO item_trade (propuesta_id, publicacion_id, rol_item, cantidad)
SELECT (SELECT max(id) FROM propuesta_trade), p.id, 'OFERTA', 1
FROM publicacion_inventario p
WHERE p.usuario_id = (SELECT id FROM usuarios WHERE username = 'bob')
  AND p.carta_id = (SELECT id FROM cartas_catalogo WHERE nombre = 'Pikachu' AND numero_set = '58/102');

INSERT INTO item_trade (propuesta_id, publicacion_id, rol_item, cantidad)
SELECT (SELECT max(id) FROM propuesta_trade), p.id, 'SOLICITUD', 1
FROM publicacion_inventario p
WHERE p.usuario_id = (SELECT id FROM usuarios WHERE username = 'carol')
  AND p.carta_id = (SELECT id FROM cartas_catalogo WHERE nombre = 'Dark Magician' AND numero_set = 'LOB-005');

INSERT INTO mensaje_chat (propuesta_id, emisor_id, contenido, created_at)
SELECT (SELECT max(id) FROM propuesta_trade),
       (SELECT id FROM usuarios WHERE username = 'bob'),
       'Hola, ¿te interesa cambiar tu Dark Magician por mi Pikachu?',
       now() - interval '1 hour';

COMMIT;
