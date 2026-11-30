-- V9: el precio de una publicación pasa a ser opcional.
-- Sin precio (NULL) la carta solo se cambia por otras cartas; con precio, el dueño
-- también acepta dinero (lo acuerdan por el chat: la plataforma no mueve dinero).
-- chk_publicacion_precio (precio_unitario > 0) sigue vigente: un NULL lo cumple.
ALTER TABLE publicacion_inventario
    ALTER COLUMN precio_unitario DROP NOT NULL;
