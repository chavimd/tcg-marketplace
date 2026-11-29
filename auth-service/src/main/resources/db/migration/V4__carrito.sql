-- V4: Carrito de compras persistente por usuario.

CREATE TABLE carrito (
    id          bigserial PRIMARY KEY,
    usuario_id  bigint NOT NULL UNIQUE REFERENCES usuarios (id) ON DELETE CASCADE,
    created_at  timestamptz DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE carrito_item (
    id          bigserial PRIMARY KEY,
    carrito_id  bigint  NOT NULL REFERENCES carrito (id) ON DELETE CASCADE,
    producto_id bigint  NOT NULL REFERENCES producto_sellado_catalogo (id) ON DELETE CASCADE,
    cantidad    integer NOT NULL,
    added_at    timestamptz DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT carrito_item_cantidad_check CHECK (cantidad > 0),
    CONSTRAINT carrito_item_unico UNIQUE (carrito_id, producto_id)
);

CREATE INDEX idx_carrito_item_carrito ON carrito_item (carrito_id);