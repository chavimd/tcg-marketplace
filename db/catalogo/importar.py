#!/usr/bin/env python3
"""Importador de catálogos de cartas para Black Deck TCG: Pokémon, Yu-Gi-Oh! y Magic.

Descarga los datos abiertos, los convierte y los carga en PostgreSQL.
Es idempotente: nunca borra nada, solo inserta o actualiza (clave única juego + numero_set + nombre).

  docker compose --env-file .env.local --profile catalogo run --rm catalogo [pokemon|yugioh|magic|todos]
  opciones: --refrescar (vuelve a descargar)  --solo-sql (genera el SQL sin cargarlo)

Fuentes: PokemonTCG/pokemon-tcg-data (GitHub), YGOPRODeck API y Scryfall (bulk "oracle_cards").
Las imágenes se muestran desde el enlace original; para producción conviene copiarlas a MinIO.
"""
import gzip
import json
import os
import pathlib
import subprocess
import sys
import time
import urllib.request

DATOS = pathlib.Path(os.environ.get("CATALOGO_DATOS", "/datos"))
CABECERAS = {"User-Agent": "BlackDeck-catalogo/1.0 (proyecto academico)", "Accept": "application/json"}
LOTE = 1500

JUEGOS = {
    "pokemon": ("Pokemon", "Cartas coleccionables de Pokemon."),
    "yugioh": ("Yu-Gi-Oh!", "Duelos, monstruos icónicos y rarezas clásicas de Konami."),
    "magic": ("Magic", "El juego de cartas coleccionables original: tierras, hechizos y planeswalkers."),
}


def abrir(url, intentos=4):
    for i in range(1, intentos + 1):
        try:
            return urllib.request.urlopen(urllib.request.Request(url, headers=CABECERAS), timeout=180)
        except Exception as error:  # noqa: BLE001 - se reintenta con cualquier fallo de red
            print(f"  reintento {i}/{intentos} {url}: {error}", flush=True)
            time.sleep(2 * i)
    raise SystemExit(f"No se pudo descargar {url}")


def descargar(url, destino, refrescar=False):
    if destino.exists() and destino.stat().st_size > 0 and not refrescar:
        return destino
    destino.parent.mkdir(parents=True, exist_ok=True)
    parcial = destino.with_name(destino.name + ".part")
    with abrir(url) as respuesta, parcial.open("wb") as salida:
        while True:
            bloque = respuesta.read(1 << 20)
            if not bloque:
                break
            salida.write(bloque)
    parcial.replace(destino)
    return destino


def corto(texto, largo):
    texto = (texto or "").strip() if isinstance(texto, str) else texto
    return texto[:largo] if texto else None


# --------------------------------------------------------------------------- Pokémon
def pokemon(refrescar):
    base = "https://raw.githubusercontent.com/PokemonTCG/pokemon-tcg-data/master"
    carpeta = DATOS / "pokemon"
    sets = json.loads(descargar(f"{base}/sets/en.json", carpeta / "sets.json", refrescar).read_text("utf-8"))
    por_id = {s["id"]: s for s in sets}
    for n, s in enumerate(sets, 1):
        destino = carpeta / "cards" / f"{s['id']}.json"
        if refrescar or not destino.exists():
            print(f"  [{n}/{len(sets)}] {s['id']} {s['name']}", flush=True)
        descargar(f"{base}/cards/en/{s['id']}.json", destino, refrescar)
    for archivo in sorted((carpeta / "cards").glob("*.json")):
        s = por_id.get(archivo.stem, {})
        for c in json.loads(archivo.read_text("utf-8")):
            imgs = c.get("images") or {}
            partes = []
            for hab in c.get("abilities") or []:
                partes.append(f"{hab.get('name', '')}: {hab.get('text', '')}".strip(": "))
            for ata in c.get("attacks") or []:
                partes.append(f"{ata.get('name', '')}: {ata.get('text', '')}".strip(": "))
            partes += c.get("rules") or []
            if c.get("flavorText"):
                partes.append(c["flavorText"])
            tipos = c.get("types") or []
            yield {
                "nombre": corto(c["name"], 100),
                "numero_set": corto(c["id"], 30),
                "set_nombre": corto(s.get("name") or "Sin set", 100),
                "rareza": corto(c.get("rarity") or "Sin rareza", 40),
                "tipo": corto(" · ".join([c.get("supertype", "")] + (c.get("subtypes") or [])).strip(" ·"), 50),
                "color": corto(tipos[0] if tipos else None, 30),
                "texto_carta": " | ".join(p for p in partes if p) or None,
                "imagen_url": imgs.get("small") or imgs.get("large"),
                "metadata_extra": {
                    "numero": c.get("number"), "hp": c.get("hp"), "artista": c.get("artist"),
                    "serie": s.get("series"), "lanzamiento": s.get("releaseDate"),
                    "imagen_grande": imgs.get("large"),
                },
            }


# --------------------------------------------------------------------------- Yu-Gi-Oh!
def yugioh(refrescar):
    archivo = descargar("https://db.ygoprodeck.com/api/v7/cardinfo.php", DATOS / "yugioh" / "cardinfo.json", refrescar)
    for c in json.loads(archivo.read_text("utf-8"))["data"]:
        sets = c.get("card_sets") or []
        primero = sets[0] if sets else {}
        imgs = (c.get("card_images") or [{}])[0]
        yield {
            "nombre": corto(c["name"], 100),
            "numero_set": corto(primero.get("set_code") or f"YGO-{c['id']}", 30),
            "set_nombre": corto(primero.get("set_name") or "Sin set", 100),
            "rareza": corto(primero.get("set_rarity") or "Sin rareza", 40),
            "tipo": corto(c.get("type"), 50),
            "color": corto(c.get("attribute") or c.get("race"), 30),
            "texto_carta": c.get("desc"),
            "imagen_url": imgs.get("image_url_small") or imgs.get("image_url"),
            "metadata_extra": {
                "id": c.get("id"), "raza": c.get("race"), "arquetipo": c.get("archetype"),
                "ataque": c.get("atk"), "defensa": c.get("def"), "nivel": c.get("level"),
                "imagen_grande": imgs.get("image_url"),
            },
        }


# --------------------------------------------------------------------------- Magic
COLORES_MAGIC = {"W": "Blanco", "U": "Azul", "B": "Negro", "R": "Rojo", "G": "Verde"}
LAYOUTS_EXCLUIDOS = {"token", "double_faced_token", "emblem", "art_series", "vanguard", "planar", "scheme"}


def magic(refrescar):
    destino = DATOS / "magic" / "oracle-cards.json"
    if refrescar or not destino.exists() or destino.stat().st_size == 0:
        with abrir("https://api.scryfall.com/bulk-data") as r:
            listado = json.load(r)
        item = next((x for x in listado.get("data", []) if x.get("type") == "oracle_cards"), None)
        if item is None:
            raise SystemExit(f"Scryfall no devolvió oracle_cards: {str(listado)[:300]}")
        # El enlace de descarga está en data.scryfall.io; se busca por valor por si cambia el nombre del campo.
        enlace = next((v for v in item.values() if isinstance(v, str) and v.startswith("https://data.scryfall.io/")), None)
        if enlace is None:
            raise SystemExit(f"Sin enlace de descarga en: {item}")
        print(f"  descargando {enlace}", flush=True)
        descargar(enlace, destino, True)
    with destino.open("rb") as crudo:
        comprimido = crudo.read(2) == b"\x1f\x8b"  # Scryfall entrega el bulk comprimido en gzip
    with (gzip.open(destino, "rt", encoding="utf-8") if comprimido else destino.open(encoding="utf-8")) as fh:
        for linea in fh:  # el archivo de Scryfall trae una carta por línea: no se carga entero en memoria
            linea = linea.strip().rstrip(",")
            if not linea.startswith("{"):
                continue
            c = json.loads(linea)
            if (c.get("lang") != "en" or "paper" not in (c.get("games") or [])
                    or c.get("layout") in LAYOUTS_EXCLUIDOS or c.get("set_type") in ("memorabilia", "token")):
                continue
            caras = c.get("card_faces") or [{}]
            imagenes = c.get("image_uris") or caras[0].get("image_uris") or {}
            colores = c.get("colors") or caras[0].get("colors") or []
            color = "Incoloro" if not colores else (COLORES_MAGIC.get(colores[0]) if len(colores) == 1 else "Multicolor")
            texto = c.get("oracle_text") or " // ".join(f.get("oracle_text", "") for f in caras if f.get("oracle_text"))
            yield {
                "nombre": corto(c["name"], 100),
                "numero_set": corto(f"{c.get('set', 'x')}-{c.get('collector_number', '0')}", 30),
                "set_nombre": corto(c.get("set_name") or "Sin set", 100),
                "rareza": corto((c.get("rarity") or "sin rareza").capitalize(), 40),
                "tipo": corto(c.get("type_line"), 50),
                "color": corto(color, 30),
                "texto_carta": texto or None,
                "imagen_url": imagenes.get("normal") or imagenes.get("small"),
                "metadata_extra": {
                    "coste_mana": c.get("mana_cost"), "valor_mana": c.get("cmc"),
                    "artista": c.get("artist"), "lanzamiento": c.get("released_at"),
                },
            }


FUENTES = {"pokemon": pokemon, "yugioh": yugioh, "magic": magic}


# --------------------------------------------------------------------------- SQL
def escribir_sql(clave, filas, destino):
    nombre, descripcion = JUEGOS[clave]
    unicas = {}
    for fila in filas:
        if fila["nombre"] and fila["numero_set"]:
            unicas[(fila["numero_set"], fila["nombre"])] = fila
    filas = list(unicas.values())
    with destino.open("w", encoding="utf-8", newline="\n") as out:
        out.write("BEGIN;\n")
        out.write("INSERT INTO juegos_tcg (nombre, descripcion) VALUES ('%s', '%s') ON CONFLICT (nombre) DO NOTHING;\n"
                  % (nombre.replace("'", "''"), descripcion.replace("'", "''")))
        for i in range(0, len(filas), LOTE):
            blob = json.dumps(filas[i:i + LOTE], ensure_ascii=False)
            assert "$json$" not in blob
            out.write(
                "INSERT INTO cartas_catalogo (juego_id, nombre, numero_set, set_nombre, rareza, tipo, color, "
                "texto_carta, imagen_url, metadata_extra)\n"
                "SELECT (SELECT id FROM juegos_tcg WHERE nombre = '%s'), x.nombre, x.numero_set, x.set_nombre, x.rareza, "
                "x.tipo, x.color, x.texto_carta, x.imagen_url, x.metadata_extra\n"
                "FROM jsonb_to_recordset($json$%s$json$::jsonb) AS x(nombre text, numero_set text, set_nombre text, "
                "rareza text, tipo text, color text, texto_carta text, imagen_url text, metadata_extra jsonb)\n"
                "ON CONFLICT (juego_id, numero_set, nombre) DO UPDATE SET set_nombre = EXCLUDED.set_nombre, "
                "rareza = EXCLUDED.rareza, tipo = EXCLUDED.tipo, color = EXCLUDED.color, "
                "texto_carta = EXCLUDED.texto_carta, imagen_url = EXCLUDED.imagen_url, "
                "metadata_extra = EXCLUDED.metadata_extra;\n" % (nombre.replace("'", "''"), blob))
        out.write("COMMIT;\n")
    return len(filas)


# Las cartas de demostración (sin imagen) toman la de su equivalente oficial: primero la misma
# impresión (set + número) y, si no existe, cualquier impresión con el mismo nombre.
COMPLETAR_IMAGENES = """
UPDATE cartas_catalogo d SET imagen_url = i.imagen_url
FROM cartas_catalogo i
WHERE d.imagen_url IS NULL AND d.juego_id = i.juego_id AND i.numero_set LIKE '%-%'
  AND lower(i.nombre) = lower(d.nombre) AND lower(i.set_nombre) = lower(d.set_nombre)
  AND i.metadata_extra->>'numero' = split_part(d.numero_set, '/', 1);
UPDATE cartas_catalogo d SET imagen_url = i.imagen_url
FROM cartas_catalogo i
WHERE d.imagen_url IS NULL AND i.imagen_url IS NOT NULL AND d.juego_id = i.juego_id AND d.id <> i.id
  AND lower(i.nombre) = lower(d.nombre);
"""


def psql(*args):
    subprocess.run(["psql", "-v", "ON_ERROR_STOP=1", "-q", *args], check=True)


def main(argv):
    refrescar = "--refrescar" in argv
    solo_sql = "--solo-sql" in argv
    pedidos = [a for a in argv if not a.startswith("--")] or ["todos"]
    claves = list(FUENTES) if "todos" in pedidos else pedidos
    for clave in claves:
        if clave not in FUENTES:
            raise SystemExit(f"Juego desconocido: {clave} (usa pokemon, yugioh, magic o todos)")
    for clave in claves:
        print(f"== {JUEGOS[clave][0]} ==", flush=True)
        destino = DATOS / clave / "cartas.sql"
        destino.parent.mkdir(parents=True, exist_ok=True)
        total = escribir_sql(clave, FUENTES[clave](refrescar), destino)
        print(f"  {total} cartas -> {destino}", flush=True)
        if not solo_sql:
            psql("-f", str(destino))
            print("  cargado en la base", flush=True)
    if not solo_sql:
        psql("-c", COMPLETAR_IMAGENES)
        psql("-c", "SELECT j.nombre AS juego, count(c.id) AS cartas FROM juegos_tcg j "
                   "LEFT JOIN cartas_catalogo c ON c.juego_id = j.id GROUP BY j.nombre ORDER BY j.nombre")


if __name__ == "__main__":
    main(sys.argv[1:])
