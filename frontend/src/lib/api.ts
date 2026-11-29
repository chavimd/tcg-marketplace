const API_BASE = (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/, "") ?? "";
const TOKEN_KEY = "sobrecambio.token";
const REFRESH_KEY = "sobrecambio.refresh";

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function getRefreshToken(): string | null {
  return localStorage.getItem(REFRESH_KEY);
}

export function saveToken(token: string): void {
  localStorage.setItem(TOKEN_KEY, token);
}

export function saveSession(accessToken: string, refreshToken: string | null | undefined): void {
  localStorage.setItem(TOKEN_KEY, accessToken);
  if (refreshToken) {
    localStorage.setItem(REFRESH_KEY, refreshToken);
  }
}

export function clearToken(): void {
  localStorage.removeItem(TOKEN_KEY);
  localStorage.removeItem(REFRESH_KEY);
}

export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.name = "ApiError";
    this.status = status;
  }
}

interface RequestOptions {
  method?: "GET" | "POST" | "PATCH" | "PUT" | "DELETE";
  body?: unknown;
  headers?: Record<string, string>;
  signal?: AbortSignal;
}

interface RefreshResponse {
  accessToken: string;
  refreshToken: string;
}

/**
 * Un solo refresh a la vez: si varias peticiones reciben 401 juntas, comparten la misma
 * promesa. Sin esto, la rotación de un solo uso revocaría el token de las demás.
 */
let refrescoEnCurso: Promise<string> | null = null;

async function renovarSesion(): Promise<string> {
  if (refrescoEnCurso) return refrescoEnCurso;

  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    throw new ApiError(401, "La sesión venció.");
  }

  refrescoEnCurso = (async () => {
    const response = await fetch(`${API_BASE}/api/auth/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ refreshToken }),
    });
    if (!response.ok) {
      throw new ApiError(response.status, "La sesión venció.");
    }
    const data = (await response.json()) as RefreshResponse;
    saveSession(data.accessToken, data.refreshToken);
    return data.accessToken;
  })();

  try {
    return await refrescoEnCurso;
  } finally {
    refrescoEnCurso = null;
  }
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  return request<T>(path, options, true);
}

async function request<T>(path: string, options: RequestOptions, puedeRenovar: boolean): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json", ...options.headers };
  const token = getToken();
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  if (options.body !== undefined) {
    headers["Content-Type"] = "application/json";
  }

  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      method: options.method ?? "GET",
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === "AbortError") {
      throw error;
    }
    throw new ApiError(0, "No se pudo conectar con el servidor.");
  }

  const renovable =
    puedeRenovar &&
    response.status === 401 &&
    token !== null &&
    !path.startsWith("/api/auth/refresh") &&
    !path.startsWith("/api/auth/login");

  if (renovable) {
    try {
      await renovarSesion();
      return await request<T>(path, options, false);
    } catch {
      clearToken();
      window.dispatchEvent(new Event("auth:expired"));
    }
  } else if (response.status === 401 && token) {
    clearToken();
    window.dispatchEvent(new Event("auth:expired"));
  }

  if (!response.ok) {
    throw new ApiError(response.status, await readError(response));
  }

  if (response.status === 204) {
    return undefined as T;
  }

  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

async function readError(response: Response): Promise<string> {
  try {
    const data = (await response.json()) as { detail?: string; message?: string; error?: string };
    return data.detail ?? data.message ?? data.error ?? `Error ${response.status}`;
  } catch {
    return `Error ${response.status}`;
  }
}

export function notifyCartChanged(): void {
  window.dispatchEvent(new Event("cart:changed"));
}

export function queryString(params: Record<string, string | number | undefined | null>): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === "") continue;
    search.set(key, String(value));
  }
  const result = search.toString();
  return result ? `?${result}` : "";
}

export function websocketUrl(): string {
  const explicit = import.meta.env.VITE_WS_URL as string | undefined;
  if (explicit) return explicit;
  const scheme = window.location.protocol === "https:" ? "wss" : "ws";
  return `${scheme}://${window.location.host}/ws`;
}
