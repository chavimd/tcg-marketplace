import { useEffect, useState, type FormEvent } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { Empty, ErrorNote, Loading, Pagination } from "../components/ui";
import { api, notifyCartChanged, queryString } from "../lib/api";
import { useAuth } from "../lib/auth";
import { formatBs, gameSlug } from "../lib/format";
import type { Juego, Page, Producto } from "../lib/types";
import { useResource } from "../lib/useResource";

const PAGE_SIZE = 24;
const TIPOS = ["BOOSTER_BOX", "HALF_BOOSTER_BOX", "SOBRE", "BUNDLE", "MYSTERY_BOX"];
const IDIOMAS = ["ES", "EN", "JP"];
const ORDENES = [
  { value: "", label: "Destacados" },
  { value: "precio-asc", label: "Precio: menor a mayor" },
  { value: "precio-desc", label: "Precio: mayor a menor" },
  { value: "nombre", label: "Alfabéticamente, A-Z" },
];

function ordenar(lista: Producto[], orden: string): Producto[] {
  const copia = [...lista];
  switch (orden) {
    case "precio-asc":
      return copia.sort((a, b) => a.precioReferencia - b.precioReferencia);
    case "precio-desc":
      return copia.sort((a, b) => b.precioReferencia - a.precioReferencia);
    case "nombre":
      return copia.sort((a, b) => a.nombre.localeCompare(b.nombre, "es"));
    default:
      // Destacados primero y, dentro de cada grupo, los que tienen stock.
      return copia.sort(
        (a, b) =>
          Number(b.destacado) - Number(a.destacado) || Number(b.stock > 0) - Number(a.stock > 0),
      );
  }
}

function tipoLabel(tipo: string): string {
  return tipo.replace(/_/g, " ");
}

export function Store() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const [params, setParams] = useSearchParams();
  const [adding, setAdding] = useState<number | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  async function addToCart(productoId: number) {
    if (!user) {
      navigate("/entrar");
      return;
    }
    setAdding(productoId);
    try {
      await api("/api/cart/items", { method: "POST", body: { productId: productoId, quantity: 1 } });
      notifyCartChanged();
      setToast("Añadido al carrito");
      setTimeout(() => setToast(null), 2000);
    } catch (e) {
      setToast(e instanceof Error ? e.message : "Error");
      setTimeout(() => setToast(null), 3000);
    } finally {
      setAdding(null);
    }
  }
  const game = params.get("game") ?? "";
  const tipo = params.get("tipo") ?? "";
  const idioma = params.get("idioma") ?? "";
  const term = params.get("q") ?? "";
  const orden = params.get("orden") ?? "";
  const page = Math.max(0, Number.parseInt(params.get("page") ?? "0", 10) || 0);

  const [draft, setDraft] = useState(term);
  useEffect(() => setDraft(term), [term]);

  const juegos = useResource<Juego[]>("/api/games");
  const productos = useResource<Page<Producto>>(
    `/api/products${queryString({ game, tipo, idioma, q: term, soloActivos: "true", page, size: PAGE_SIZE })}`,
  );

  function update(next: Record<string, string | number | null>) {
    const merged = new URLSearchParams(params);
    for (const [key, value] of Object.entries(next)) {
      if (value === null || value === "") merged.delete(key);
      else merged.set(key, String(value));
    }
    setParams(merged, { replace: true });
  }

  function onSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    update({ q: draft.trim(), page: null });
  }

  const totalElements = productos.data?.totalElements ?? 0;
  const visibles = ordenar(productos.data?.content ?? [], orden);

  return (
    <>
      <section className="bg-night text-bone">
        <div className="shell flex flex-wrap items-end justify-between gap-4 py-9 sm:py-11">
          <div>
            <h1 className="text-[clamp(2.5rem,6vw,4rem)]">Tienda</h1>
            <p className="mt-2 max-w-lg text-sm leading-relaxed text-bone/60">
              Productos sellados oficiales por franquicia. Boosters, boxes, ETB y más.
            </p>
          </div>
          <p className="tabnum text-sm text-bone/60">
            {productos.loading ? "Contando…" : `${totalElements} productos`}
          </p>
        </div>
      </section>

      <div className="border-b border-rule bg-paper">
        <form className="shell flex flex-wrap items-end gap-3 py-4" onSubmit={onSearch}>
          <label className="min-w-[14rem] flex-1">
            <span className="sr-only">Buscar producto</span>
            <input className="field" type="search" placeholder="Buscar por nombre"
              value={draft} onChange={(e) => setDraft(e.target.value)} />
          </label>
          <label className="w-full sm:w-44">
            <span className="sr-only">Juego</span>
            <select className="field" value={game}
              onChange={(e) => update({ game: e.target.value, page: null })}>
              <option value="">Todos los juegos</option>
              {juegos.data?.map((j) => <option key={j.id} value={j.nombre}>{j.nombre}</option>)}
            </select>
          </label>
          <label className="w-full sm:w-44">
            <span className="sr-only">Tipo</span>
            <select className="field" value={tipo}
              onChange={(e) => update({ tipo: e.target.value, page: null })}>
              <option value="">Todos los tipos</option>
              {TIPOS.map((t) => <option key={t} value={t}>{t.replace(/_/g, " ")}</option>)}
            </select>
          </label>
          <label className="w-full sm:w-32">
            <span className="sr-only">Idioma</span>
            <select className="field" value={idioma}
              onChange={(e) => update({ idioma: e.target.value, page: null })}>
              <option value="">Todos</option>
              {IDIOMAS.map((i) => <option key={i} value={i}>{i}</option>)}
            </select>
          </label>
          <button type="submit" className="btn btn-ink">Buscar</button>
        </form>
      </div>

      <section className="shell py-8 sm:py-10">
        <nav aria-label="Franquicias" className="store-tiles">
          <button type="button" className="store-tile" data-active={game === ""}
            onClick={() => update({ game: null, page: null })}>
            <span className="store-tile__mark">TCG</span>
            <span className="store-tile__name">Todo</span>
          </button>
          {juegos.data?.map((j) => (
            <button key={j.id} type="button" className="store-tile" data-game={gameSlug(j.nombre)}
              data-active={game === j.nombre}
              onClick={() => update({ game: game === j.nombre ? null : j.nombre, page: null })}>
              <span className="store-tile__mark">{j.nombre.slice(0, 2).toUpperCase()}</span>
              <span className="store-tile__name">{j.nombre}</span>
            </button>
          ))}
        </nav>

        <div className="mb-6 flex flex-wrap items-center justify-between gap-3 border-b border-rule pb-3">
          <p className="text-xs font-semibold uppercase tracking-[0.12em] text-muted">
            {productos.loading ? "Cargando…" : `${totalElements} ${totalElements === 1 ? "producto" : "productos"}`}
          </p>
          <label className="flex items-center gap-2 text-xs font-semibold uppercase tracking-[0.12em] text-muted">
            Ordenar por
            <select className="field h-9 w-auto py-0 text-sm normal-case tracking-normal text-ink" value={orden}
              onChange={(e) => update({ orden: e.target.value })}>
              {ORDENES.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}
            </select>
          </label>
        </div>

        {productos.loading ? <Loading label="Cargando productos" /> : null}
        {productos.error ? <ErrorNote message={productos.error} onRetry={productos.reload} /> : null}
        {!productos.loading && !productos.error ? (
          (productos.data?.content.length ?? 0) > 0 ? (
            <>
              <div className="grid grid-cols-2 gap-x-5 gap-y-9 md:grid-cols-3 lg:grid-cols-4">
                {visibles.map((p) => {
                  const agotado = p.stock <= 0;
                  return (
                    <article key={p.id} className="product-card" data-game={gameSlug(p.juegoNombre)}
                      data-agotado={agotado}>
                      <div className="product-card__plate">
                        {agotado ? (
                          <span className="product-card__badge product-card__badge--agotado">Agotado</span>
                        ) : p.destacado ? (
                          <span className="product-card__badge product-card__badge--destacado">Destacado</span>
                        ) : null}
                        {p.imagenUrl ? (
                          <img src={p.imagenUrl} alt={p.nombre} loading="lazy" decoding="async"
                            className="product-card__image" />
                        ) : (
                          <span className="product-card__monogram" aria-hidden="true">
                            {p.juegoNombre.slice(0, 2).toUpperCase()}
                          </span>
                        )}
                      </div>
                      <div className="product-card__body">
                        <p className="product-card__kicker">
                          {tipoLabel(p.tipoProducto)} · {p.idioma}
                        </p>
                        <h3 className="product-card__title">{p.nombre}</h3>
                        <p className="text-xs text-muted">{p.juegoNombre}</p>
                        <div className="mt-auto pt-3">
                          <p className="product-card__price tabnum">{formatBs(p.precioReferencia)}</p>
                          <button className="btn btn-ink product-card__cta" type="button"
                            disabled={agotado || adding === p.id}
                            onClick={() => addToCart(p.id)}>
                            {agotado ? "Agotado" : adding === p.id ? "Añadiendo…" : "Añadir al carrito"}
                          </button>
                        </div>
                      </div>
                    </article>
                  );
                })}
              </div>
              <Pagination page={page} totalPages={productos.data?.totalPages ?? 1}
                onChange={(next) => update({ page: next })} />
            </>
          ) : (
            <Empty title="No hay productos con esos filtros">
              Prueba con otra franquicia, tipo o idioma.
            </Empty>
          )
        ) : null}
      </section>
      {toast ? <div className="fixed bottom-4 right-4 rounded bg-night px-4 py-2 text-sm text-bone shadow">{toast}</div> : null}
    </>
  );
}