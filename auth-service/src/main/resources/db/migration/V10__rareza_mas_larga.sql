-- Los catálogos oficiales traen rarezas largas ("Special Illustration Rare", "Rare Holo VSTAR"...).
ALTER TABLE cartas_catalogo ALTER COLUMN rareza TYPE varchar(40);
