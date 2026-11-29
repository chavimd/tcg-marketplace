import { useEffect, useState, type FormEvent } from "react";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { ErrorNote, Loading, Pagination, StatusBadge } from "../components/ui";
import { api, ApiError } from "../lib/api";
import { formatBs, formatDateTime, metodoPagoLabel } from "../lib/format";
import type { Carta, Juego, OrdenResponse, Page, Publicacion, Usuario } from "../lib/types";
import { useResource } from "../lib/useResource";

type Feedback = { kind: "ok" | "error"; text: string } | null;

export function Admin() {
  const juegos = useResource<Juego[]>("/api/games");
  const cartas = useResource<Page<Carta>>("/api/cards?size=100");

  const [period, setPeriod] = useState<"day" | "week" | "month">("month");
  const [metrics, setMetrics] = useState<{ orders: number; revenue: number; topProducts: { name: string; value: number }[] } | null>(null);
  const [tradeStats, setTradeStats] = useState<Record<string, number>>({});
  const [users, setUsers] = useState<Usuario[]>([]);
  const [dashLoading, setDashLoading] = useState(true);
  const [dashError, setDashError] = useState<string | null>(null);

  const [orders, setOrders] = useState<Page<OrdenResponse> | null>(null);
  const [ordersPage, setOrdersPage] = useState(0);
  const [ordersLoading, setOrdersLoading] = useState(true);
  const [orderFeedback, setOrderFeedback] = useState<Feedback>(null);
  const [updatingOrder, setUpdatingOrder] = useState<number | null>(null);

  async function loadDashboard() {
    setDashLoading(true);
    setDashError(null);
    try {
      const [m, t, u] = await Promise.all([
        api<any>(`/api/admin/metrics?period=${period}`),
        api<Record<string, number>>("/api/trades/admin/resumen"),
        api<Usuario[]>("/api/auth/users"),
      ]);
      setMetrics({ orders: m.orders, revenue: m.revenue, topProducts: m.topProducts ?? [] });
      setTradeStats(t);
      setUsers(u);
    } catch (e) {
      setDashError(e instanceof Error ? e.message : "Error");
    } finally {
      setDashLoading(false);
    }
  }

  useEffect(() => { loadDashboard(); }, [period]);

  async function loadOrders(page = ordersPage) {
    setOrdersLoading(true);
    try {
      const result = await api<Page<OrdenResponse>>(`/api/orders/admin?page=${page}&size=20`);
      // Si se canceló el último pedido de la página, retrocede a una que tenga filas.
      if (result.content.length === 0 && result.totalPages > 0 && page >= result.totalPages) {
        setOrdersPage(result.totalPages - 1);
        return;
      }
      setOrders(result);
    } catch (e) {
      setDashError(e instanceof Error ? e.message : "No se pudieron cargar las órdenes.");
    } finally {
      setOrdersLoading(false);
    }
  }

  useEffect(() => { loadOrders(ordersPage); }, [ordersPage]);

  async function cambiarEstado(id: number, estado: string) {
    setUpdatingOrder(id);
    setOrderFeedback(null);
    try {
      await api<OrdenResponse>(`/api/orders/${id}/status`, {
        method: "PATCH",
        body: { estado },
      });
      setOrderFeedback({ kind: "ok", text: `Pedido #${id} actualizado a ${estado}.` });
      await Promise.all([loadOrders(), loadDashboard()]);
    } catch (e) {
      setOrderFeedback({
        kind: "error",
        text: e instanceof ApiError ? e.message : "No se pudo cambiar el estado del pedido.",
      });
    } finally {
      setUpdatingOrder(null);
    }
  }

  async function exportCsv() {
    try {
      // El CSV debe traer todo, no solo la página visible: recorre las páginas de 100.
      const first = await api<Page<OrdenResponse>>("/api/orders/admin?page=0&size=100");
      const data = [...first.content];
      for (let p = 1; p < first.totalPages; p++) {
        const next = await api<Page<OrdenResponse>>(`/api/orders/admin?page=${p}&size=100`);
        data.push(...next.content);
      }
      const lines = ["id,comprador,fecha,total,estado,metodoPago,direccionEnvio,articulos"];
      for (const o of data) {
        const articulos = o.items.reduce((acc, item) => acc + item.cantidad, 0);
        const direccion = (o.direccionEnvio ?? "").replace(/"/g, '""');
        lines.push(
          `${o.id},${o.comprador ?? ""},${o.createdAt},${o.total},${o.estado},${o.metodoPago},"${direccion}",${articulos}`,
        );
      }
      const blob = new Blob([lines.join("\n")], { type: "text/csv;charset=utf-8" });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = "ordenes.csv";
      a.click();
      URL.revokeObjectURL(url);
    } catch (e) {
      setDashError(e instanceof Error ? e.message : "Error exportando");
    }
  }

  const [juegoFeedback, setJuegoFeedback] = useState<Feedback>(null);
  const [cartaFeedback, setCartaFeedback] = useState<Feedback>(null);
  const [inventarioFeedback, setInventarioFeedback] = useState<Feedback>(null);
  const [productoFeedback, setProductoFeedback] = useState<Feedback>(null);
  const [uploadingImage, setUploadingImage] = useState(false);

  const [enviando, setEnviando] = useState<"juego" | "carta" | "inventario" | "producto" | null>(null);

  async function crearJuego(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setEnviando("juego");
    setJuegoFeedback(null);
    try {
      const juego = await api<Juego>("/api/games", {
        method: "POST",
        body: {
          nombre: String(data.get("nombre") ?? "").trim(),
          descripcion: String(data.get("descripcion") ?? "").trim() || null,
        },
      });
      setJuegoFeedback({ kind: "ok", text: `Juego creado: ${juego.nombre}.` });
      form.reset();
      juegos.reload();
    } catch (cause) {
      setJuegoFeedback({
        kind: "error",
        text: cause instanceof ApiError ? cause.message : "No se pudo crear el juego.",
      });
    } finally {
      setEnviando(null);
    }
  }

  async function crearCarta(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setEnviando("carta");
    setCartaFeedback(null);
    try {
      const carta = await api<Carta>("/api/cards", {
        method: "POST",
        body: {
          juegoId: Number(data.get("juegoId")),
          nombre: String(data.get("nombre") ?? "").trim(),
          numeroSet: String(data.get("numeroSet") ?? "").trim(),
          setNombre: String(data.get("setNombre") ?? "").trim(),
          rareza: String(data.get("rareza") ?? "").trim(),
          tipo: String(data.get("tipo") ?? "").trim() || null,
          color: String(data.get("color") ?? "").trim() || null,
          textoCarta: String(data.get("textoCarta") ?? "").trim() || null,
          imagenUrl: String(data.get("imagenUrl") ?? "").trim() || null,
        },
      });
      setCartaFeedback({ kind: "ok", text: `Carta creada: ${carta.nombre} (#${carta.id}).` });
      form.reset();
      cartas.reload();
    } catch (cause) {
      setCartaFeedback({
        kind: "error",
        text: cause instanceof ApiError ? cause.message : "No se pudo crear la carta.",
      });
    } finally {
      setEnviando(null);
    }
  }

  async function crearProducto(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setEnviando("producto");
    setProductoFeedback(null);
    try {
      const producto = await api<any>("/api/products", {
        method: "POST",
        body: {
          juegoId: Number(data.get("juegoId")),
          nombre: String(data.get("nombre") ?? "").trim(),
          tipoProducto: String(data.get("tipoProducto") ?? "").trim(),
          setColeccion: String(data.get("setColeccion") ?? "").trim() || null,
          precioReferencia: Number(data.get("precioReferencia")),
          descripcion: String(data.get("descripcion") ?? "").trim() || null,
          idioma: String(data.get("idioma") ?? "").trim() || "ES",
          stock: Number(data.get("stock") ?? 0),
          destacado: data.get("destacado") === "on",
          activo: true,
          imagenUrl: String(data.get("imagenUrl") ?? "").trim() || null,
        },
      });
      setProductoFeedback({ kind: "ok", text: `Producto creado: ${producto.nombre}.` });
      form.reset();
    } catch (cause) {
      setProductoFeedback({
        kind: "error",
        text: cause instanceof ApiError ? cause.message : "No se pudo crear el producto.",
      });
    } finally {
      setEnviando(null);
    }
  }

  async function subirImagen(event: React.ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    if (!file) return;
    setUploadingImage(true);
    try {
      const form = new FormData();
      form.append("file", file);
      form.append("folder", "productos");
      const token = localStorage.getItem("sobrecambio.token");
      const response = await fetch("/api/admin/images", {
        method: "POST",
        headers: token ? { Authorization: `Bearer ${token}` } : {},
        body: form,
      });
      if (!response.ok) {
        const data = (await response.json().catch(() => null)) as { detail?: string; message?: string } | null;
        throw new ApiError(response.status, data?.detail ?? data?.message ?? "No se pudo subir la imagen.");
      }
      const res = (await response.json()) as { url: string };
      const input = document.getElementById("prod-imagen") as HTMLInputElement | null;
      if (input) input.value = res.url;
      setProductoFeedback({ kind: "ok", text: "Imagen subida. URL asignada." });
    } catch (cause) {
      setProductoFeedback({
        kind: "error",
        text: cause instanceof ApiError ? cause.message : "No se pudo subir la imagen.",
      });
    } finally {
      setUploadingImage(false);
    }
  }

  async function asignarInventario(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setEnviando("inventario");
    setInventarioFeedback(null);
    try {
      const publicacion = await api<Publicacion>("/api/inventory/grants", {
        method: "POST",
        body: {
          username: String(data.get("username") ?? "").trim(),
          cardId: Number(data.get("cardId")),
          quantity: Number(data.get("quantity")),
          precioUnitario: Number(data.get("precioUnitario")),
          estadoConservacion: String(data.get("estadoConservacion") ?? "").trim() || null,
        },
      });
      setInventarioFeedback({
        kind: "ok",
        text: `Asignadas ${publicacion.stock} unidades a @${publicacion.username}.`,
      });
      form.reset();
    } catch (cause) {
      setInventarioFeedback({
        kind: "error",
        text: cause instanceof ApiError ? cause.message : "No se pudo asignar el inventario.",
      });
    } finally {
      setEnviando(null);
    }
  }

  const tradeData = Object.entries(tradeStats).map(([name, value]) => ({ name, value }));
  const totalTrades = Object.values(tradeStats).reduce((acc, value) => acc + value, 0);
  const ordenes = orders?.content ?? [];

  const PIE_COLORS = ["#0e1112", "#cf3d2c", "#8a6a3c", "#3c5f7e", "#6b7280"];

  return (
    <section className="shell py-8 sm:py-12">
      <div className="border-b border-rule pb-4">
        <h1 className="text-[clamp(2.2rem,5vw,3.4rem)]">Administración</h1>
        <p className="mt-2 max-w-xl text-sm text-muted">
          Alta de juegos y cartas del catálogo, y asignación de inventario a una cuenta. El
          inventario nace disponible para intercambio.
        </p>
      </div>

      {/* Dashboard */}
      <div className="mt-8 space-y-6">
        <div className="flex items-center justify-between">
          <h2 className="text-2xl">Dashboard</h2>
          <div className="flex gap-2">
            {(["day", "week", "month"] as const).map((p) => (
              <button key={p} type="button"
                className={`btn ${period === p ? "btn-ink" : "btn-outline"}`}
                onClick={() => setPeriod(p)}>
                {p === "day" ? "Día" : p === "week" ? "Semana" : "Mes"}
              </button>
            ))}
            <button type="button" className="btn btn-outline" onClick={exportCsv}>
              Exportar CSV
            </button>
          </div>
        </div>
        {dashLoading ? <Loading label="Cargando métricas" /> : null}
        {dashError ? <ErrorNote message={dashError} onRetry={loadDashboard} /> : null}
        {!dashLoading && !dashError && metrics ? (
          <>
            <div className="grid gap-4 sm:grid-cols-3">
              <div className="border border-rule p-4">
                <p className="text-sm text-muted">Órdenes</p>
                <p className="text-3xl font-medium tabnum">{metrics.orders}</p>
              </div>
              <div className="border border-rule p-4">
                <p className="text-sm text-muted">Ingresos (ref.)</p>
                <p className="text-2xl font-medium tabnum">{formatBs(metrics.revenue)}</p>
              </div>
              <div className="border border-rule p-4">
                <p className="text-sm text-muted">Trueques</p>
                <p className="text-3xl font-medium tabnum">{totalTrades}</p>
              </div>
            </div>
            <div className="grid gap-6 lg:grid-cols-2">
              <div className="border border-rule p-4">
                <p className="mb-2 text-sm font-medium">Trueques por estado</p>
                <div className="h-56">
                  {tradeData.length === 0 ? (
                    <p className="flex h-full items-center justify-center text-sm text-muted">
                      Todavía no hay trueques.
                    </p>
                  ) : (
                    <ResponsiveContainer width="100%" height="100%">
                      <PieChart>
                        <Pie data={tradeData} dataKey="value" nameKey="name" outerRadius={80}>
                          {tradeData.map((entry, index) => (
                            <Cell key={entry.name} fill={PIE_COLORS[index % PIE_COLORS.length]} />
                          ))}
                        </Pie>
                        <Tooltip />
                        <Legend />
                      </PieChart>
                    </ResponsiveContainer>
                  )}
                </div>
              </div>
              <div className="border border-rule p-4">
                <p className="mb-2 text-sm font-medium">Top productos</p>
                <div className="h-56">
                  {metrics.topProducts.length === 0 ? (
                    <p className="flex h-full items-center justify-center text-sm text-muted">
                      Todavía no hay ventas.
                    </p>
                  ) : (
                    <ResponsiveContainer width="100%" height="100%">
                      <BarChart data={metrics.topProducts}>
                        <CartesianGrid strokeDasharray="3 3" vertical={false} />
                        <XAxis dataKey="name" tick={{ fontSize: 11 }} interval={0} height={50} />
                        <YAxis allowDecimals={false} />
                        <Tooltip />
                        <Bar dataKey="value" fill="#0e1112" name="Unidades" />
                      </BarChart>
                    </ResponsiveContainer>
                  )}
                </div>
              </div>
            </div>
            <div className="border border-rule p-4">
              <p className="mb-2 text-sm font-medium">Nuevos usuarios (total): {users.length}</p>
            </div>
          </>
        ) : null}
      </div>

      {/* Pedidos */}
      <div className="mt-8 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-rule pb-2">
          <h2 className="text-2xl">Pedidos</h2>
          <p className="text-sm text-muted">
            {ordersLoading ? "Cargando…" : `${orders?.totalElements ?? 0} ${orders?.totalElements === 1 ? "pedido" : "pedidos"}`}
          </p>
        </div>
        <FeedbackLine feedback={orderFeedback} />
        {ordersLoading ? <Loading label="Cargando pedidos" /> : null}
        {!ordersLoading && ordenes.length === 0 ? (
          <p className="text-sm text-muted">Todavía no hay pedidos de la tienda.</p>
        ) : null}
        {!ordersLoading && ordenes.length > 0 ? (
          <div className="overflow-x-auto border border-rule">
            <table className="w-full min-w-[48rem] text-sm">
              <thead className="bg-paper-2 text-left text-xs uppercase tracking-wide text-muted">
                <tr>
                  <th className="px-3 py-2 font-medium">Pedido</th>
                  <th className="px-3 py-2 font-medium">Comprador</th>
                  <th className="px-3 py-2 font-medium">Fecha</th>
                  <th className="px-3 py-2 font-medium">Artículos</th>
                  <th className="px-3 py-2 text-right font-medium">Total</th>
                  <th className="px-3 py-2 font-medium">Estado</th>
                  <th className="px-3 py-2 font-medium">Acciones</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-rule">
                {ordenes.map((orden) => {
                  const articulos = orden.items.reduce((acc, item) => acc + item.cantidad, 0);
                  const enCurso = orden.estado === "PENDIENTE" || orden.estado === "PAGADA";
                  return (
                    <tr key={orden.id}>
                      <td className="px-3 py-2 font-medium tabnum">#{orden.id}</td>
                      <td className="px-3 py-2">
                        <span className="block font-medium">{orden.comprador ?? "—"}</span>
                        <span className="block max-w-[14rem] truncate text-xs text-muted">
                          {metodoPagoLabel(orden.metodoPago)}
                          {orden.direccionEnvio ? ` · ${orden.direccionEnvio}` : ""}
                        </span>
                      </td>
                      <td className="whitespace-nowrap px-3 py-2 text-muted">
                        {formatDateTime(orden.createdAt)}
                      </td>
                      <td className="px-3 py-2 tabnum">{articulos}</td>
                      <td className="whitespace-nowrap px-3 py-2 text-right font-medium tabnum">
                        {formatBs(orden.total)}
                      </td>
                      <td className="px-3 py-2">
                        <StatusBadge estado={orden.estado} />
                      </td>
                      <td className="px-3 py-2">
                        <div className="flex flex-wrap gap-1.5">
                          {orden.estado === "PENDIENTE" ? (
                            <button
                              type="button"
                              className="btn btn-ink btn-sm"
                              disabled={updatingOrder === orden.id}
                              onClick={() => cambiarEstado(orden.id, "PAGADA")}
                            >
                              Marcar pagada
                            </button>
                          ) : null}
                          {orden.estado === "PAGADA" ? (
                            <button
                              type="button"
                              className="btn btn-ink btn-sm"
                              disabled={updatingOrder === orden.id}
                              onClick={() => cambiarEstado(orden.id, "ENVIADA")}
                            >
                              Marcar enviada
                            </button>
                          ) : null}
                          {enCurso ? (
                            <button
                              type="button"
                              className="btn btn-outline btn-sm"
                              disabled={updatingOrder === orden.id}
                              onClick={() => cambiarEstado(orden.id, "CANCELADA")}
                            >
                              Cancelar
                            </button>
                          ) : null}
                          {!enCurso ? <span className="text-xs text-muted">—</span> : null}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        ) : null}
        <Pagination
          page={ordersPage}
          totalPages={orders?.totalPages ?? 1}
          onChange={setOrdersPage}
        />
        <p className="hint">
          Cancelar un pedido devuelve las unidades al stock de la tienda. Las órdenes enviadas ya
          no se pueden cancelar.
        </p>
      </div>

      <div className="mt-8 grid gap-12 lg:grid-cols-3">
        <form className="space-y-4" onSubmit={crearJuego}>
          <div>
            <h2 className="text-2xl">Nuevo juego</h2>
            <p className="hint mt-1">La franquicia que agrupa las cartas.</p>
          </div>
          <div>
            <label className="label" htmlFor="juego-nombre">
              Nombre
            </label>
            <input id="juego-nombre" name="nombre" className="field" required maxLength={50} />
          </div>
          <div>
            <label className="label" htmlFor="juego-descripcion">
              Descripción
            </label>
            <textarea
              id="juego-descripcion"
              name="descripcion"
              className="field h-24 py-2"
              rows={3}
            />
          </div>
          <button type="submit" className="btn btn-ink w-full" disabled={enviando === "juego"}>
            {enviando === "juego" ? "Creando…" : "Crear juego"}
          </button>
          <FeedbackLine feedback={juegoFeedback} />
        </form>

        <form className="space-y-4" onSubmit={crearCarta}>
          <div>
            <h2 className="text-2xl">Nueva carta</h2>
            <p className="hint mt-1">Entra al catálogo, todavía sin dueño.</p>
          </div>

          <div>
            <label className="label" htmlFor="carta-juego">
              Juego
            </label>
            <select id="carta-juego" name="juegoId" className="field" required>
              <option value="">Elige un juego</option>
              {juegos.data?.map((juego) => (
                <option key={juego.id} value={juego.id}>
                  {juego.nombre}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="label" htmlFor="carta-nombre">
              Nombre
            </label>
            <input id="carta-nombre" name="nombre" className="field" required maxLength={100} />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="label" htmlFor="carta-set-nombre">
                Set
              </label>
              <input
                id="carta-set-nombre"
                name="setNombre"
                className="field"
                required
                maxLength={100}
              />
            </div>
            <div>
              <label className="label" htmlFor="carta-numero">
                Número
              </label>
              <input
                id="carta-numero"
                name="numeroSet"
                className="field"
                required
                maxLength={30}
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="label" htmlFor="carta-rareza">
                Rareza
              </label>
              <input
                id="carta-rareza"
                name="rareza"
                className="field"
                required
                maxLength={20}
              />
            </div>
            <div>
              <label className="label" htmlFor="carta-tipo">
                Tipo
              </label>
              <input id="carta-tipo" name="tipo" className="field" maxLength={50} />
            </div>
          </div>

          <div>
            <label className="label" htmlFor="carta-imagen">
              Imagen (URL)
            </label>
            <input id="carta-imagen" name="imagenUrl" className="field" type="url" />
          </div>

          <button type="submit" className="btn btn-ink w-full" disabled={enviando === "carta"}>
            {enviando === "carta" ? "Creando…" : "Crear carta"}
          </button>
          <FeedbackLine feedback={cartaFeedback} />
        </form>

        <form className="space-y-4" onSubmit={asignarInventario}>
          <div>
            <h2 className="text-2xl">Asignar inventario</h2>
            <p className="hint mt-1">Pone cartas del catálogo en la colección de un usuario.</p>
          </div>

          <div>
            <label className="label" htmlFor="grant-username">
              Usuario
            </label>
            <input
              id="grant-username"
              name="username"
              className="field"
              required
              maxLength={50}
            />
          </div>

          <div>
            <label className="label" htmlFor="grant-carta">
              Carta
            </label>
            <select id="grant-carta" name="cardId" className="field" required>
              <option value="">Elige una carta</option>
              {cartas.data?.content.map((carta) => (
                <option key={carta.id} value={carta.id}>
                  {carta.nombre} · {carta.setNombre} (#{carta.id})
                </option>
              ))}
            </select>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="label" htmlFor="grant-cantidad">
                Cantidad
              </label>
              <input
                id="grant-cantidad"
                name="quantity"
                type="number"
                className="field"
                min={1}
                defaultValue={1}
                required
              />
            </div>
            <div>
              <label className="label" htmlFor="grant-precio">
                Valor ref.
              </label>
              <input
                id="grant-precio"
                name="precioUnitario"
                type="number"
                className="field"
                min={0.01}
                step={0.01}
                defaultValue={1}
                required
              />
            </div>
          </div>

          <div>
            <label className="label" htmlFor="grant-estado">
              Estado de conservación
            </label>
            <input
              id="grant-estado"
              name="estadoConservacion"
              className="field"
              placeholder="Near Mint, Played…"
              maxLength={30}
            />
          </div>

          <button
            type="submit"
            className="btn btn-ink w-full"
            disabled={enviando === "inventario"}
          >
            {enviando === "inventario" ? "Asignando…" : "Asignar inventario"}
          </button>
          <FeedbackLine feedback={inventarioFeedback} />
        </form>
      </div>

      <form className="space-y-4 mt-8" onSubmit={crearProducto}>
        <div>
          <h2 className="text-2xl">Nuevo producto sellado</h2>
          <p className="hint mt-1">Boosters, boxes, ETB, tins y bundles para la tienda.</p>
        </div>
        <div>
          <label className="label" htmlFor="prod-juego">Juego</label>
          <select id="prod-juego" name="juegoId" className="field" required>
            <option value="">Elige un juego</option>
            {juegos.data?.map((juego) => (
              <option key={juego.id} value={juego.id}>{juego.nombre}</option>
            ))}
          </select>
        </div>
        <div>
          <label className="label" htmlFor="prod-nombre">Nombre</label>
          <input id="prod-nombre" name="nombre" className="field" required maxLength={150} />
        </div>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="label" htmlFor="prod-tipo">Tipo</label>
            <select id="prod-tipo" name="tipoProducto" className="field" required>
              <option value="SOBRE">SOBRE</option>
              <option value="BOOSTER_BOX">BOOSTER BOX</option>
              <option value="HALF_BOOSTER_BOX">HALF BOOSTER BOX</option>
              <option value="BUNDLE">BUNDLE</option>
              <option value="MYSTERY_BOX">MYSTERY BOX</option>
            </select>
          </div>
          <div>
            <label className="label" htmlFor="prod-idioma">Idioma</label>
            <select id="prod-idioma" name="idioma" className="field">
              <option value="ES">ES</option>
              <option value="EN">EN</option>
              <option value="JP">JP</option>
            </select>
          </div>
        </div>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="label" htmlFor="prod-set">Set/Colección</label>
            <input id="prod-set" name="setColeccion" className="field" maxLength={100} />
          </div>
          <div>
            <label className="label" htmlFor="prod-precio">Precio ref.</label>
            <input id="prod-precio" name="precioReferencia" type="number" className="field" min={0.01} step={0.01} required />
          </div>
        </div>
        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="label" htmlFor="prod-stock">Stock</label>
            <input id="prod-stock" name="stock" type="number" className="field" min={0} defaultValue={0} />
          </div>
          <div className="flex items-end">
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" name="destacado" /> Destacado
            </label>
          </div>
        </div>
        <div>
          <label className="label" htmlFor="prod-descripcion">Descripción</label>
          <textarea id="prod-descripcion" name="descripcion" className="field h-20 py-2" rows={2} />
        </div>
        <div>
          <label className="label" htmlFor="prod-imagen">Imagen (URL/CDN)</label>
          <input id="prod-imagen" name="imagenUrl" className="field" type="url" />
        </div>
        <div>
          <label className="label" htmlFor="prod-file">O subir una imagen</label>
          <input id="prod-file" type="file" accept="image/*" className="field"
            onChange={subirImagen} disabled={uploadingImage} />
          {uploadingImage ? <p className="hint mt-1">Subiendo…</p> : null}
        </div>
        <button type="submit" className="btn btn-ink w-full" disabled={enviando === "producto"}>
          {enviando === "producto" ? "Creando…" : "Crear producto"}
        </button>
        <FeedbackLine feedback={productoFeedback} />
      </form>

      {(juegos.loading || cartas.loading) && <Loading label="Cargando catálogo" />}
      {juegos.error ? <ErrorNote message={juegos.error} onRetry={juegos.reload} /> : null}
      {cartas.error ? <ErrorNote message={cartas.error} onRetry={cartas.reload} /> : null}
    </section>
  );
}

function FeedbackLine({ feedback }: { feedback: Feedback }) {
  if (!feedback) return null;
  return (
    <p className={feedback.kind === "error" ? "form-error" : "text-sm text-ink"} role="status">
      {feedback.text}
    </p>
  );
}
