-- V5: las órdenes creadas por JPA enviaban created_at explícito en NULL y anulaban
-- el DEFAULT de la columna, dejando las métricas del dashboard sin datos.
UPDATE ordenes
SET created_at = CURRENT_TIMESTAMP
WHERE created_at IS NULL;

ALTER TABLE ordenes
    ALTER COLUMN created_at SET NOT NULL;
