-- V8: Refresh tokens con rotación y revocación.
-- El access token dura minutos; el refresh se guarda hasheado para poder revocarlo
-- en logout, al rotarlo o al cambiar la contraseña.

CREATE TABLE refresh_tokens (
    id         bigserial PRIMARY KEY,
    usuario_id bigint      NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    token_hash varchar(64) NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    revoked    boolean     NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_refresh_tokens_usuario ON refresh_tokens (usuario_id);
CREATE INDEX idx_refresh_tokens_expira ON refresh_tokens (expires_at) WHERE revoked = false;
