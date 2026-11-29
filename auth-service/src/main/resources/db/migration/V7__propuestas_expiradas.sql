-- V7: Expiración de propuestas de trueque.
-- Una propuesta PENDIENTE que nadie responde deja cartas comprometidas en la vista del
-- emisor. trade-service la pasa a EXPIRADA con un job programado (app.trades.*).
-- El índice parcial acelera ese barrido: solo mira las pendientes por fecha.

ALTER TABLE propuesta_trade DROP CONSTRAINT IF EXISTS chk_propuesta_trade_estado;

ALTER TABLE propuesta_trade
    ADD CONSTRAINT chk_propuesta_trade_estado
        CHECK (estado IN ('PENDIENTE', 'ACEPTADA', 'RECHAZADA', 'CANCELADA', 'EXPIRADA'));

CREATE INDEX idx_trade_pendientes_created_at
    ON propuesta_trade (created_at)
    WHERE estado = 'PENDIENTE';
