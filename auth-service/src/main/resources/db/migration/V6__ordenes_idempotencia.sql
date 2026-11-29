-- V6: Idempotencia de checkout.
-- Permite que un reintento del cliente (doble clic, red caída) no cree dos órdenes.
-- La clave es opcional; los pedidos sin clave quedan con NULL y no colisionan.

ALTER TABLE ordenes ADD COLUMN idempotency_key varchar(80);

CREATE UNIQUE INDEX uq_ordenes_comprador_idempotency
    ON ordenes (comprador_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
