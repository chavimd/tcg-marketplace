const dateFormatter = new Intl.DateTimeFormat("es-BO", {
  day: "2-digit",
  month: "short",
  year: "numeric",
});

const dateTimeFormatter = new Intl.DateTimeFormat("es-BO", {
  day: "2-digit",
  month: "short",
  hour: "2-digit",
  minute: "2-digit",
});

// El mercado es boliviano: todos los importes se muestran en bolivianos (BOB).
const bsFormatter = new Intl.NumberFormat("es-BO", {
  style: "currency",
  currency: "BOB",
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

export function formatDate(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : dateFormatter.format(date);
}

export function formatDateTime(value: string): string {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : dateTimeFormatter.format(date);
}

export function formatBs(value: number): string {
  return bsFormatter.format(value);
}

/** Precio opcional de una publicación: sin precio la carta es solo para trueque. */
export function formatPrecio(value: number | null | undefined): string {
  return value == null ? "Solo trueque" : bsFormatter.format(value);
}

/** Convierte "12,50" o "12.50" en número; vacío = sin precio (solo trueque). */
export function parsePrecio(raw: string): number | null | "invalido" {
  const text = raw.trim().replace(",", ".");
  if (text === "") return null;
  const value = Number(text);
  return Number.isFinite(value) && value >= 0.01 ? value : "invalido";
}

/** Stable slug used to pick a per-game accent in the card face. */
export function gameSlug(name: string | null | undefined): string {
  if (!name) return "otro";
  return name
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase()
    .trim()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "");
}

export function gameGlyph(name: string | null | undefined): string {
  if (!name) return "?";
  const clean = name.trim();
  return clean ? clean.charAt(0).toUpperCase() : "?";
}

export function estadoLabel(estado: string): string {
  switch (estado) {
    case "PENDIENTE":
      return "Pendiente";
    case "PAGADA":
      return "Pagada";
    case "ENVIADA":
      return "Enviada";
    case "ACEPTADA":
      return "Aceptada";
    case "RECHAZADA":
      return "Rechazada";
    case "CANCELADA":
      return "Cancelada";
    case "EXPIRADA":
      return "Expirada";
    case "DISPONIBLE":
      return "Disponible";
    case "RESERVADA":
      return "Reservada";
    case "OCULTA":
      return "Oculta";
    default:
      return estado;
  }
}

export function plural(count: number, one: string, many: string): string {
  return count === 1 ? one : many;
}

export function metodoPagoLabel(metodo: string | null | undefined): string {
  switch (metodo) {
    case "TRANSFERENCIA":
      return "Transferencia";
    case "CONTRAENTREGA":
      return "Contra entrega";
    case "QR_BOLIVIA":
      return "QR Bolivia";
    default:
      return metodo ?? "—";
  }
}
