import { useEffect, useRef, useState, type FormEvent } from "react";
import { api, ApiError, queryString } from "../lib/api";
import { parsePrecio } from "../lib/format";
import type { Carta, Juego, Page, Publicacion } from "../lib/types";
import { useResource } from "../lib/useResource";
import { CardFace } from "./CardFace";

const ESTADOS = ["Mint", "Near Mint", "Lightly Played", "Played"];

interface Props {
  open: boolean;
  onClose: () => void;
  onPublished: () => void;
}

/** Ventana para publicar una carta propia: se busca y se elige, sin escribir el nombre completo. */
export function PublishCardModal({ open, onClose, onPublished }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const searchRef = useRef<HTMLInputElement>(null);
  const juegos = useResource<Juego[]>("/api/games");
  const [juego, setJuego] = useState("");
  const [busqueda, setBusqueda] = useState("");
  const [termino, setTermino] = useState("");
  const [elegida, setElegida] = useState<Carta | null>(null);
  const [cantidad, setCantidad] = useState("1");
  const [estado, setEstado] = useState("Mint");
  const [precio, setPrecio] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;
    if (open && !dialog.open) {
      dialog.showModal();
      searchRef.current?.focus();
    }
    if (!open && dialog.open) dialog.close();
  }, [open]);

  // Espera a que la persona deje de teclear antes de consultar.
  useEffect(() => {
    const timer = window.setTimeout(() => setTermino(busqueda.trim()), 250);
    return () => window.clearTimeout(timer);
  }, [busqueda]);

  const buscando = open && !elegida && termino.length >= 2;
  const resultados = useResource<Page<Carta>>(
    buscando ? `/api/cards${queryString({ game: juego, q: termino, size: 12 })}` : null,
  );
  const lista = buscando ? (resultados.data?.content ?? []) : [];
  const total = resultados.data?.totalElements ?? 0;

  function reiniciar() {
    setElegida(null);
    setBusqueda("");
    setTermino("");
    setCantidad("1");
    setEstado("Mint");
    setPrecio("");
    setError(null);
  }

  async function publicar(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending) return;
    setError(null);
    setOk(null);
    if (!elegida) return setError("Busca y elige la carta que tienes.");
    const precioNumero = parsePrecio(precio);
    if (precioNumero === "invalido") return setError("El precio debe ser mayor a 0, o déjalo vacío.");
    const unidades = Number(cantidad);
    if (!Number.isInteger(unidades) || unidades < 1 || unidades > 999) {
      return setError("La cantidad debe estar entre 1 y 999.");
    }
    setSending(true);
    try {
      await api<Publicacion>("/api/inventory/me", {
        method: "POST",
        body: {
          cardId: elegida.id,
          quantity: unidades,
          precioUnitario: precioNumero,
          estadoConservacion: estado,
        },
      });
      setOk(`Publicaste ${elegida.nombre}. Ya aparece en el catálogo; puedes publicar otra.`);
      reiniciar();
      onPublished();
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "No se pudo publicar la carta.");
    } finally {
      setSending(false);
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="publicar-titulo"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === dialogRef.current) onClose();
      }}
      className="m-auto w-[min(42rem,calc(100vw-2rem))] max-h-[calc(100vh-2rem)] overflow-y-auto border border-rule border-t-4 border-t-signal bg-paper p-0 text-ink backdrop:bg-black/70"
    >
      <form onSubmit={publicar} noValidate className="p-5 sm:p-7">
        <div className="flex items-start justify-between gap-4">
          <div>
            <h2 id="publicar-titulo" className="text-2xl font-semibold">
              Publicar una carta
            </h2>
            <p className="hint mt-1">
              Busca tu carta y haz clic para elegirla. El precio es opcional: sin precio solo se
              cambia por otras cartas; con precio también aceptas dinero (lo acuerdan por el chat).
            </p>
          </div>
          <button type="button" className="btn btn-outline btn-sm" onClick={onClose} aria-label="Cerrar">
            ✕
          </button>
        </div>

        <div className="mt-5">
          {elegida ? (
            <div className="flex items-center gap-4 border border-rule p-3">
              <div className="w-16 shrink-0">
                <CardFace card={elegida} variant="mini" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="truncate font-semibold">{elegida.nombre}</p>
                <p className="truncate text-sm text-muted">
                  {[elegida.setNombre, elegida.rareza, elegida.juego].filter(Boolean).join(" · ")}
                </p>
              </div>
              <button type="button" className="btn btn-outline btn-sm" onClick={() => setElegida(null)}>
                Cambiar
              </button>
            </div>
          ) : (
            <>
              <div className="grid gap-3 sm:grid-cols-[10rem_1fr]">
                <label className="field">
                  <span className="label">Juego</span>
                  <select value={juego} onChange={(event) => setJuego(event.target.value)}>
                    <option value="">Todos</option>
                    {(juegos.data ?? []).map((item) => (
                      <option key={item.id} value={item.nombre}>
                        {item.nombre}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="field">
                  <span className="label">Busca tu carta</span>
                  <input
                    type="search"
                    ref={searchRef}
                    autoComplete="off"
                    value={busqueda}
                    placeholder="Ej. Pikachu, Charizard…"
                    onChange={(event) => setBusqueda(event.target.value)}
                  />
                </label>
              </div>
              <div className="mt-2 min-h-[3rem]" aria-live="polite">
                {termino.length < 2 ? (
                  <p className="hint">Escribe al menos 2 letras del nombre.</p>
                ) : resultados.loading ? (
                  <p className="hint">Buscando…</p>
                ) : resultados.error ? (
                  <p className="form-error">{resultados.error}</p>
                ) : lista.length === 0 ? (
                  <p className="hint">No encontramos cartas con ese nombre.</p>
                ) : (
                  <>
                    <ul className="max-h-72 divide-y divide-rule overflow-y-auto border border-rule">
                      {lista.map((carta) => (
                        <li key={carta.id}>
                          <button
                            type="button"
                            className="flex w-full items-center gap-3 p-2 text-left hover:bg-black/5"
                            onClick={() => setElegida(carta)}
                          >
                            <span className="w-10 shrink-0">
                              <CardFace card={carta} variant="mini" />
                            </span>
                            <span className="min-w-0 flex-1">
                              <span className="block truncate text-sm font-semibold">{carta.nombre}</span>
                              <span className="block truncate text-xs text-muted">
                                {[carta.setNombre, carta.rareza].filter(Boolean).join(" · ")}
                                {carta.metadataExtra && carta.metadataExtra.numero
                                  ? ` · #${String(carta.metadataExtra.numero)}`
                                  : ""}
                              </span>
                            </span>
                          </button>
                        </li>
                      ))}
                    </ul>
                    {total > lista.length ? (
                      <p className="hint mt-1">
                        Hay {total} coincidencias; escribe más letras para afinar.
                      </p>
                    ) : null}
                  </>
                )}
              </div>
            </>
          )}
        </div>

        <div className="mt-4 grid gap-4 sm:grid-cols-3">
          <label className="field">
            <span className="label">Cantidad</span>
            <input
              type="number"
              min={1}
              max={999}
              value={cantidad}
              onChange={(event) => setCantidad(event.target.value)}
            />
          </label>
          <label className="field">
            <span className="label">Estado</span>
            <select value={estado} onChange={(event) => setEstado(event.target.value)}>
              {ESTADOS.map((item) => (
                <option key={item} value={item}>
                  {item}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span className="label">Precio en Bs (opcional)</span>
            <input
              type="text"
              inputMode="decimal"
              value={precio}
              placeholder="Vacío = solo trueque"
              onChange={(event) => setPrecio(event.target.value)}
            />
          </label>
        </div>

        {error ? (
          <p className="form-error mt-3" role="alert">
            {error}
          </p>
        ) : null}
        {ok ? (
          <p className="hint mt-3 font-semibold" role="status">
            {ok}
          </p>
        ) : null}

        <div className="mt-5 flex flex-wrap gap-3">
          <button type="submit" className="btn btn-signal" disabled={sending || !elegida}>
            {sending ? "Publicando…" : "Publicar carta"}
          </button>
          <button type="button" className="btn btn-outline" onClick={onClose}>
            Cerrar
          </button>
        </div>
      </form>
    </dialog>
  );
}
