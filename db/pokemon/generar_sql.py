"""Convierte los JSON descargados (db/pokemon/data) en db/pokemon/cartas.sql.

El SQL es idempotente: no borra nada y actualiza las cartas que ya existen
(clave única juego + numero_set + nombre). Uso:  python db/pokemon/generar_sql.py
"""
import json
import pathlib

AQUI = pathlib.Path(__file__).resolve().parent
DATOS = AQUI / "data"
SALIDA = AQUI / "cartas.sql"
LOTE = 1500


def corto(texto, largo):
    texto = (texto or "").strip()
    return texto[:largo] if texto else None


def texto_carta(c):
    partes = []
    for hab in c.get("abilities") or []:
        partes.append(f"{hab.get('name', '')}: {hab.get('text', '')}".strip(": "))
    for ata in c.get("attacks") or []:
        partes.append(f"{ata.get('name', '')}: {ata.get('text', '')}".strip(": "))
    partes += c.get("rules") or []
    if c.get("flavorText"):
        partes.append(c["flavorText"])
    return " | ".join(p for p in partes if p) or None


def convertir(c, s):
    imgs = c.get("images") or {}
    tipos = c.get("types") or []
    subtipos = c.get("subtypes") or []
    tipo = " · ".join([c.get("supertype", "")] + subtipos).strip(" ·")
    return {
        "nombre": corto(c["name"], 100),
        "numero_set": corto(c["id"], 30),
        "set_nombre": corto(s.get("name") or "Sin set", 100),
        "rareza": corto(c.get("rarity") or "Sin rareza", 40),
        "tipo": corto(tipo, 50),
        "color": corto(tipos[0] if tipos else None, 30),
        "texto_carta": texto_carta(c),
        "imagen_url": imgs.get("small") or imgs.get("large"),
        "metadata_extra": {
            "numero": c.get("number"),
            "hp": c.get("hp"),
            "artista": c.get("artist"),
            "serie": s.get("series"),
            "lanzamiento": s.get("releaseDate"),
            "imagen_grande": imgs.get("large"),
        },
    }


def main():
    sets = {s["id"]: s for s in json.loads((DATOS / "sets.json").read_text(encoding="utf-8"))}
    cartas = {}
    for f in sorted((DATOS / "cards").glob("*.json")):
        for c in json.loads(f.read_text(encoding="utf-8")):
            fila = convertir(c, sets.get(f.stem, {}))
            cartas[(fila["numero_set"], fila["nombre"])] = fila
    filas = list(cartas.values())
    with SALIDA.open("w", encoding="utf-8", newline="\n") as out:
        out.write("BEGIN;\n")
        out.write("INSERT INTO juegos_tcg (nombre, descripcion) VALUES "
                  "('Pokemon', 'Cartas coleccionables de Pokemon.') ON CONFLICT (nombre) DO NOTHING;\n")
        for i in range(0, len(filas), LOTE):
            blob = json.dumps(filas[i:i + LOTE], ensure_ascii=False)
            assert "$json$" not in blob
            out.write(
                "INSERT INTO cartas_catalogo (juego_id, nombre, numero_set, set_nombre, rareza, tipo, color, "
                "texto_carta, imagen_url, metadata_extra)\n"
                "SELECT (SELECT id FROM juegos_tcg WHERE nombre = 'Pokemon'), x.nombre, x.numero_set, x.set_nombre, "
                "x.rareza, x.tipo, x.color, x.texto_carta, x.imagen_url, x.metadata_extra\n"
                "FROM jsonb_to_recordset($json$" + blob + "$json$::jsonb) AS x(nombre text, numero_set text, "
                "set_nombre text, rareza text, tipo text, color text, texto_carta text, imagen_url text, "
                "metadata_extra jsonb)\n"
                "ON CONFLICT (juego_id, numero_set, nombre) DO UPDATE SET set_nombre = EXCLUDED.set_nombre, "
                "rareza = EXCLUDED.rareza, tipo = EXCLUDED.tipo, color = EXCLUDED.color, "
                "texto_carta = EXCLUDED.texto_carta, imagen_url = EXCLUDED.imagen_url, "
                "metadata_extra = EXCLUDED.metadata_extra;\n")
        # Las cartas de demostración de Pokémon (sin imagen) toman la de su equivalente oficial.
        out.write(
            "UPDATE cartas_catalogo d SET imagen_url = i.imagen_url\n"
            "FROM cartas_catalogo i\n"
            "WHERE d.imagen_url IS NULL AND d.juego_id = i.juego_id AND i.numero_set LIKE '%-%'\n"
            "  AND lower(i.nombre) = lower(d.nombre) AND lower(i.set_nombre) = lower(d.set_nombre)\n"
            "  AND i.metadata_extra->>'numero' = split_part(d.numero_set, '/', 1);\n")
        out.write("COMMIT;\n")
    print(f"{len(filas)} cartas -> {SALIDA}")


if __name__ == "__main__":
    main()
