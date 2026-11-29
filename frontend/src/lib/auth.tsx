import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { api, clearToken, getRefreshToken, getToken, saveSession } from "./api";
import type { AuthResponse, Usuario } from "./types";

interface AuthContextValue {
  user: Usuario | null;
  loading: boolean;
  login: (username: string, password: string) => Promise<void>;
  register: (username: string, email: string, password: string) => Promise<void>;
  logout: () => void;
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<Usuario | null>(null);
  const [loading, setLoading] = useState(() => Boolean(getToken()));

  useEffect(() => {
    if (!getToken()) {
      setLoading(false);
      return;
    }
    let active = true;
    api<Usuario>("/api/auth/me")
      .then((profile) => {
        if (active) setUser(profile);
      })
      .catch(() => {
        if (active) {
          clearToken();
          setUser(null);
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    const onExpired = () => setUser(null);
    window.addEventListener("auth:expired", onExpired);
    return () => window.removeEventListener("auth:expired", onExpired);
  }, []);

  const login = useCallback(async (username: string, password: string) => {
    const auth = await api<AuthResponse>("/api/auth/login", {
      method: "POST",
      body: { username, password },
    });
    saveSession(auth.accessToken, auth.refreshToken);
    setUser(auth.user);
  }, []);

  const register = useCallback(async (username: string, email: string, password: string) => {
    const auth = await api<AuthResponse>("/api/auth/register", {
      method: "POST",
      body: { username, email, password },
    });
    saveSession(auth.accessToken, auth.refreshToken);
    setUser(auth.user);
  }, []);

  const logout = useCallback(() => {
    const refreshToken = getRefreshToken();
    if (refreshToken) {
      // Revoca el refresh en el servidor; si falla la red, la sesión local igual se cierra.
      void api<void>("/api/auth/logout", { method: "POST", body: { refreshToken } }).catch(
        () => undefined,
      );
    }
    clearToken();
    setUser(null);
  }, []);

  const changePassword = useCallback(
    async (currentPassword: string, newPassword: string) => {
      await api<void>("/api/auth/me/password", {
        method: "PATCH",
        body: { currentPassword, newPassword },
      });
      // El backend revoca los refresh tokens: hay que volver a entrar.
      clearToken();
      setUser(null);
    },
    [],
  );

  const value = useMemo<AuthContextValue>(
    () => ({ user, loading, login, register, logout, changePassword }),
    [user, loading, login, register, logout, changePassword],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth debe usarse dentro de AuthProvider");
  }
  return context;
}
