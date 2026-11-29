import { useEffect, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { Empty, ErrorNote, Loading } from "../components/ui";
import { api, notifyCartChanged } from "../lib/api";
import type { CarritoResponse } from "../lib/types";
import { useAuth } from "../lib/auth";
import { formatBs, metodoPagoLabel } from "../lib/format";

const METODOS = ["QR_BOLIVIA", "TRANSFERENCIA", "CONTRAENTREGA"];

function nuevaClaveCheckout(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

export function Cart() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const [cart, setCart] = useState<CarritoResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [checkingOut, setCheckingOut] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [direccion, setDireccion] = useState("");
  const [notas, setNotas] = useState("");
  const [metodoPago, setMetodoPago] = useState("QR_BOLIVIA");
  // Se conserva entre reintentos: el backend devuelve la misma orden si el primer
  // intento llegó a crearse y la red falló al responder.
  const checkoutKey = useRef<string | null>(null);

  async function load() {
    setLoading(true);
    setError(null);
    try {
      const data = await api<CarritoResponse>("/api/cart");
      setCart(data);
    } catch (e) {
      setError(e instanceof Error ? e.message : "Error");
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => { if (user) load(); else setLoading(false); }, [user]);

  async function updateQty(id: number, quantity: number) {
    try {
      await api(`/api/cart/items/${id}?quantity=${quantity}`, { method: "PATCH" });
      notifyCartChanged();
      await load();
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "No se pudo actualizar la cantidad.");
    }
  }

  async function remove(id: number) {
    try {
      await api(`/api/cart/items/${id}`, { method: "DELETE" });
      notifyCartChanged();
      await load();
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "No se pudo quitar el producto.");
    }
  }

  async function checkout() {
    setCheckingOut(true);
    setMessage(null);
    if (!direccion.trim()) {
      setMessage("Ingresá una dirección de envío para confirmar el pedido.");
      setCheckingOut(false);
      return;
    }
    try {
      if (!checkoutKey.current) {
        checkoutKey.current = nuevaClaveCheckout();
      }
      const order = await api<{ id: number }>("/api/orders/checkout", {
        method: "POST",
        headers: { "Idempotency-Key": checkoutKey.current },
        body: {
          metodoPago,
          direccionEnvio: direccion.trim(),
          notas: notas.trim() || null,
        },
      });
      checkoutKey.current = null;
      setMessage(`Orden #${order.id} creada.`);
      setDireccion("");
      setNotas("");
      notifyCartChanged();
      await load();
    } catch (e) {
      setMessage(e instanceof Error ? e.message : "Error en checkout");
    } finally {
      setCheckingOut(false);
    }
  }

  if (!user) {
    return (
      <section className="shell py-16">
        <p>Debes iniciar sesión para ver tu carrito.</p>
        <button className="btn btn-ink mt-4" onClick={() => navigate("/entrar")}>Entrar</button>
      </section>
    );
  }
  if (loading) return <div className="shell py-16"><Loading label="Cargando carrito" /></div>;
  if (error) return <div className="shell py-16"><ErrorNote message={error} onRetry={load} /></div>;

  const items = cart?.items ?? [];
  const created = message?.startsWith("Orden #") ?? false;

  return (
    <>
      <section className="bg-ink text-paper">
        <div className="shell flex flex-wrap items-end justify-between gap-4 py-9 sm:py-11">
          <div>
            <h1 className="text-[clamp(2.5rem,6vw,4rem)]">Carrito</h1>
            <p className="mt-2 max-w-lg text-sm leading-relaxed text-paper/60">
              Productos sellados seleccionados. La compra se confirma con el método de pago elegido.
            </p>
          </div>
          <p className="tabnum text-sm text-paper/60">
            {cart?.totalItems ?? 0} {cart?.totalItems === 1 ? "artículo" : "artículos"}
          </p>
        </div>
      </section>

      <section className="shell py-8 sm:py-10">
        {items.length === 0 ? (
          <div className="space-y-6">
            {message ? (
              <p className="border border-rule bg-paper-2 px-4 py-3 text-sm" role="status">
                {message}{" "}
                {created ? (
                  <Link to="/pedidos" className="link-underline">Ver mis pedidos</Link>
                ) : (
                  <Link to="/tienda" className="link-underline">Seguir comprando</Link>
                )}
              </p>
            ) : null}
            <Empty title="Tu carrito está vacío">
              <Link to="/tienda" className="link-underline">Explorar la tienda</Link>
            </Empty>
          </div>
        ) : (
          <div className="grid gap-8 lg:grid-cols-[1fr_22rem]">
            <div className="divide-y divide-rule border-y border-rule">
              {items.map((item) => (
                <div key={item.id} className="flex flex-wrap items-center gap-3 py-4 sm:flex-nowrap">
                  <div className="grid h-16 w-16 shrink-0 place-items-center overflow-hidden border border-rule bg-paper-2">
                    {item.imagenUrl ? (
                      <img src={item.imagenUrl} alt={item.nombre} loading="lazy" decoding="async" className="h-full w-full object-cover" />
                    ) : (
                      <span className="font-display text-xl text-ink/30">
                        {item.nombre.slice(0, 2).toUpperCase()}
                      </span>
                    )}
                  </div>
                  <div className="min-w-0 flex-1 basis-36">
                    <p className="truncate font-medium leading-snug">{item.nombre}</p>
                    <p className="mt-1 text-sm text-muted">{formatBs(item.precioUnitario)} c/u</p>
                  </div>
                  <label className="flex flex-col items-center gap-1">
                    <span className="sr-only">Cantidad de {item.nombre}</span>
                    <input type="number" min={1} value={item.cantidad}
                      onChange={(e) => updateQty(item.id, Number(e.target.value) || 1)}
                      className="field w-16 text-center tabnum" />
                  </label>
                  <span className="tabnum w-auto text-right font-semibold sm:w-24">{formatBs(item.subtotal)}</span>
                  <button className="btn btn-outline text-xs" onClick={() => remove(item.id)}>
                    Quitar
                  </button>
                </div>
              ))}
            </div>

            <aside className="h-fit border border-rule bg-paper p-5">
              <h2 className="font-display text-xl">Resumen</h2>
              <dl className="mt-4 space-y-2 text-sm">
                <div className="flex justify-between">
                  <dt className="text-muted">Artículos</dt>
                  <dd className="tabnum">{cart?.totalItems ?? 0}</dd>
                </div>
                <div className="flex justify-between border-t border-rule pt-3 text-base">
                  <dt className="font-medium">Total</dt>
                  <dd className="tabnum font-display text-xl">{formatBs(cart?.total ?? 0)}</dd>
                </div>
              </dl>

              <div className="mt-5 space-y-3 border-t border-rule pt-4">
                <div>
                  <label className="label" htmlFor="checkout-direccion">Dirección de envío</label>
                  <input
                    id="checkout-direccion"
                    className="field"
                    value={direccion}
                    onChange={(e) => setDireccion(e.target.value)}
                    placeholder="Calle, número, ciudad"
                    maxLength={255}
                    required
                  />
                </div>
                <div>
                  <label className="label" htmlFor="checkout-metodo">Método de pago</label>
                  <select
                    id="checkout-metodo"
                    className="field"
                    value={metodoPago}
                    onChange={(e) => setMetodoPago(e.target.value)}
                  >
                    {METODOS.map((metodo) => (
                      <option key={metodo} value={metodo}>{metodoPagoLabel(metodo)}</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="label" htmlFor="checkout-notas">Notas (opcional)</label>
                  <textarea
                    id="checkout-notas"
                    className="field h-20 py-2"
                    rows={2}
                    value={notas}
                    onChange={(e) => setNotas(e.target.value)}
                    placeholder="Referencia, horario de entrega…"
                    maxLength={500}
                  />
                </div>
              </div>

              <button className="btn btn-ink mt-5 w-full" onClick={checkout} disabled={checkingOut}>
                {checkingOut ? "Procesando…" : "Finalizar compra"}
              </button>
              {message && !created ? <p className="mt-3 text-sm text-signal">{message}</p> : null}
            </aside>
          </div>
        )}
      </section>
    </>
  );
}
