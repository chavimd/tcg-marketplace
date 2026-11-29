import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Empty, ErrorNote, Loading, Pagination, StatusBadge } from "../components/ui";
import { api } from "../lib/api";
import { useAuth } from "../lib/auth";
import { formatBs, formatDateTime, metodoPagoLabel } from "../lib/format";
import type { OrdenResponse, Page } from "../lib/types";

const PASOS = ["PENDIENTE", "PAGADA", "ENVIADA"] as const;
const TAMANO_PAGINA = 10;

function pasoActual(estado: string): number {
  const index = PASOS.indexOf(estado as (typeof PASOS)[number]);
  return index === -1 ? -1 : index;
}

export function Orders() {
  const { user } = useAuth();
  const [data, setData] = useState<Page<OrdenResponse> | null>(null);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState<number | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  const orders = data?.content ?? null;
  const total = data?.totalElements ?? 0;

  async function load() {
    setLoading(true);
    setError(null);
    try {
      const resultado = await api<Page<OrdenResponse>>(
        `/api/orders/me?page=${page}&size=${TAMANO_PAGINA}`,
      );
      setData(resultado);
    } catch (e) {
      setError(e instanceof Error ? e.message : "No se pudieron cargar tus pedidos.");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    if (user) load();
    else setLoading(false);
  }, [user, page]);

  async function cancelar(id: number) {
    setCancelling(id);
    setMessage(null);
    try {
      await api<OrdenResponse>(`/api/orders/${id}/cancel`, { method: "PATCH" });
      setMessage(`Pedido #${id} cancelado. El stock volvió a la tienda.`);
      await load();
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "No se pudo cancelar el pedido.");
    } finally {
      setCancelling(null);
    }
  }

  return (
    <>
      <section className="bg-ink text-paper">
        <div className="shell flex flex-wrap items-end justify-between gap-4 py-9 sm:py-11">
          <div>
            <h1 className="text-[clamp(2.5rem,6vw,4rem)]">Mis pedidos</h1>
            <p className="mt-2 max-w-lg text-sm leading-relaxed text-paper/60">
              Historial de compras de productos sellados y el estado de cada envío.
            </p>
          </div>
          <p className="tabnum text-sm text-paper/60">
            {loading ? "Contando…" : `${total} ${total === 1 ? "pedido" : "pedidos"}`}
          </p>
        </div>
      </section>

      <section className="shell py-8 sm:py-10">
        {message ? (
          <p className="mb-6 border border-rule bg-paper-2 px-4 py-3 text-sm" role="status">
            {message}
          </p>
        ) : null}

        {loading ? <Loading label="Cargando pedidos" /> : null}
        {error ? <ErrorNote message={error} onRetry={load} /> : null}

        {!loading && !error ? (
          (orders?.length ?? 0) === 0 ? (
            <Empty title="Todavía no hiciste pedidos">
              <Link to="/tienda" className="link-underline">Explorar la tienda</Link>
            </Empty>
          ) : (
            <div className="space-y-6">
              {orders?.map((orden) => {
                const paso = pasoActual(orden.estado);
                return (
                  <article key={orden.id} className="border border-rule bg-paper">
                    <header className="flex flex-wrap items-center justify-between gap-3 border-b border-rule px-4 py-3 sm:px-5">
                      <div>
                        <p className="font-display text-xl">Pedido #{orden.id}</p>
                        <p className="text-xs text-muted">{formatDateTime(orden.createdAt)}</p>
                      </div>
                      <div className="flex items-center gap-3">
                        <StatusBadge estado={orden.estado} />
                        <span className="tabnum font-display text-xl">{formatBs(orden.total)}</span>
                      </div>
                    </header>

                    {paso >= 0 ? (
                      <ol className="flex flex-wrap items-center gap-2 border-b border-rule px-4 py-3 text-xs sm:px-5">
                        {PASOS.map((p, index) => (
                          <li key={p} className="flex items-center gap-2">
                            <span
                              className={`inline-flex h-5 w-5 items-center justify-center rounded-full border text-[0.6875rem] font-semibold ${
                                index <= paso ? "border-ink bg-ink text-paper" : "border-rule text-muted"
                              }`}
                              aria-hidden="true"
                            >
                              {index + 1}
                            </span>
                            <span className={index <= paso ? "font-medium" : "text-muted"}>
                              {p === "PENDIENTE" ? "Pendiente" : p === "PAGADA" ? "Pagada" : "Enviada"}
                            </span>
                            {index < PASOS.length - 1 ? (
                              <span className="text-rule" aria-hidden="true">—</span>
                            ) : null}
                          </li>
                        ))}
                      </ol>
                    ) : null}

                    <ul className="divide-y divide-rule px-4 sm:px-5">
                      {orden.items.map((item) => (
                        <li key={item.id ?? `${item.nombreSnapshot}-${item.cantidad}`} className="flex flex-wrap items-center gap-3 py-3">
                          <span className="min-w-0 flex-1 basis-40 text-sm font-medium leading-snug">
                            {item.nombreSnapshot}
                          </span>
                          <span className="tabnum text-sm text-muted">
                            {item.cantidad} × {formatBs(item.precioUnitario)}
                          </span>
                          <span className="tabnum w-24 text-right text-sm font-semibold">
                            {formatBs(item.subtotal)}
                          </span>
                        </li>
                      ))}
                    </ul>

                    <footer className="flex flex-wrap items-end justify-between gap-4 border-t border-rule px-4 py-4 sm:px-5">
                      <div className="space-y-1 text-sm">
                        <p>
                          <span className="text-muted">Envío: </span>
                          {orden.direccionEnvio ?? "Sin dirección"}
                        </p>
                        <p>
                          <span className="text-muted">Pago: </span>
                          {metodoPagoLabel(orden.metodoPago)}
                        </p>
                        {orden.notas ? (
                          <p className="max-w-md text-muted">Nota: {orden.notas}</p>
                        ) : null}
                      </div>
                      {orden.estado === "PENDIENTE" ? (
                        <button
                          type="button"
                          className="btn btn-outline btn-sm"
                          disabled={cancelling === orden.id}
                          onClick={() => cancelar(orden.id)}
                        >
                          {cancelling === orden.id ? "Cancelando…" : "Cancelar pedido"}
                        </button>
                      ) : null}
                    </footer>
                  </article>
                );
              })}
              <Pagination page={page} totalPages={data?.totalPages ?? 1} onChange={setPage} />
            </div>
          )
        ) : null}

        <p className="mt-8 text-sm text-muted">
          ¿Buscás algo más?{" "}
          <Link to="/tienda" className="link-underline">Volver a la tienda</Link>
        </p>
      </section>
    </>
  );
}
