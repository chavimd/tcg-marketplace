export type Rol = "CLIENTE" | "ADMIN";

export interface Juego {
  id: number;
  nombre: string;
  descripcion: string | null;
}

export interface Carta {
  id: number;
  juegoId: number;
  juego: string;
  nombre: string;
  numeroSet: string | null;
  setNombre: string | null;
  rareza: string | null;
  tipo: string | null;
  color: string | null;
  textoCarta: string | null;
  imagenUrl: string | null;
  metadataExtra: Record<string, unknown> | null;
}

export type EstadoPublicacion = "DISPONIBLE" | "RESERVADA" | "OCULTA";

export interface Publicacion {
  id: number;
  usuarioId: number;
  username: string;
  tipoItem: string;
  carta: Carta | null;
  estadoConservacion: string | null;
  /** null = solo trueque (el dueño no puso precio). */
  precioUnitario: number | null;
  stock: number;
  estadoPublicacion: EstadoPublicacion;
  createdAt: string;
}

export interface Producto {
  id: number;
  juegoId: number;
  juegoNombre: string;
  nombre: string;
  tipoProducto: string;
  setColeccion: string | null;
  precioReferencia: number;
  descripcion: string | null;
  idioma: string;
  stock: number;
  destacado: boolean;
  activo: boolean;
  imagenUrl: string | null;
}

export interface CarritoItemResponse {
  id: number;
  productoId: number;
  nombre: string;
  imagenUrl: string | null;
  precioUnitario: number;
  cantidad: number;
  subtotal: number;
}

export interface CarritoResponse {
  carritoId: number | null;
  items: CarritoItemResponse[];
  total: number;
  totalItems: number;
}

export interface DetalleOrdenResponse {
  id: number | null;
  productoId: number | null;
  nombreSnapshot: string;
  cantidad: number;
  precioUnitario: number;
  subtotal: number;
}

export interface OrdenResponse {
  id: number;
  total: number;
  estado: string;
  metodoPago: string;
  direccionEnvio: string | null;
  notas: string | null;
  createdAt: string;
  comprador: string | null;
  items: DetalleOrdenResponse[];
}

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface Usuario {
  id: number;
  username: string;
  email: string;
  rol: Rol;
  createdAt?: string;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: Usuario;
}

export type EstadoPropuesta = "PENDIENTE" | "ACEPTADA" | "RECHAZADA" | "CANCELADA" | "EXPIRADA";

export interface Participante {
  id: number;
  username: string;
}

export type RolItem = "OFERTA" | "SOLICITUD";

export interface ItemTrade {
  id: number;
  rol: RolItem;
  cantidad: number;
  publicacionId: number;
  cartaId: number | null;
  cartaNombre: string | null;
  numeroSet: string | null;
  setNombre: string | null;
  rareza: string | null;
  imagenUrl: string | null;
  juego: string | null;
  precioUnitario: number | null;
  estadoConservacion: string | null;
  usuarioId: number;
  username: string;
}

export interface Propuesta {
  id: number;
  estado: EstadoPropuesta;
  createdAt: string;
  emisor: Participante;
  receptor: Participante;
  items: ItemTrade[];
}

export interface MensajeChat {
  id: number;
  tradeId: number;
  senderUsername: string;
  content: string;
  sentAt: string;
}
