import { useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { ApiError } from "../lib/api";
import { useAuth } from "../lib/auth";

export function Cuenta() {
  const { user, changePassword } = useAuth();
  const navigate = useNavigate();

  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [repeatPassword, setRepeatPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    if (newPassword !== repeatPassword) {
      setError("La nueva contraseña y su repetición no coinciden.");
      return;
    }
    setSending(true);
    try {
      await changePassword(currentPassword, newPassword);
      navigate("/entrar?cambiada=1", { replace: true });
    } catch (cause) {
      setError(cause instanceof ApiError ? cause.message : "No se pudo cambiar la contraseña.");
    } finally {
      setSending(false);
    }
  }

  return (
    <>
      <section className="bg-ink text-paper">
        <div className="shell py-9 sm:py-11">
          <h1 className="text-[clamp(2.5rem,6vw,4rem)]">Mi cuenta</h1>
          <p className="mt-2 max-w-lg text-sm leading-relaxed text-paper/60">
            Cambiá tu contraseña. Al guardarla se cierran las sesiones abiertas en otros
            dispositivos y vas a tener que entrar de nuevo.
          </p>
        </div>
      </section>

      <section className="shell grid gap-8 py-10 md:grid-cols-[1.1fr_0.9fr]">
        <div className="ticket">
          <h2 className="text-2xl">Cambiar contraseña</h2>
          <p className="mt-1 text-sm text-muted">
            Sesión como <span className="font-medium text-ink">@{user?.username}</span>.
          </p>

          <form className="mt-6 space-y-4" onSubmit={onSubmit}>
            <div>
              <label className="label" htmlFor="currentPassword">
                Contraseña actual
              </label>
              <input
                id="currentPassword"
                className="field"
                type="password"
                autoComplete="current-password"
                required
                value={currentPassword}
                onChange={(event) => setCurrentPassword(event.target.value)}
              />
            </div>

            <div>
              <label className="label" htmlFor="newPassword">
                Nueva contraseña
              </label>
              <input
                id="newPassword"
                className="field"
                type="password"
                autoComplete="new-password"
                minLength={8}
                maxLength={72}
                required
                value={newPassword}
                onChange={(event) => setNewPassword(event.target.value)}
              />
              <p className="mt-1 text-xs text-muted">Entre 8 y 72 caracteres.</p>
            </div>

            <div>
              <label className="label" htmlFor="repeatPassword">
                Repetir nueva contraseña
              </label>
              <input
                id="repeatPassword"
                className="field"
                type="password"
                autoComplete="new-password"
                minLength={8}
                maxLength={72}
                required
                value={repeatPassword}
                onChange={(event) => setRepeatPassword(event.target.value)}
              />
            </div>

            {error ? (
              <p className="form-error" role="alert">
                {error}
              </p>
            ) : null}

            <button type="submit" className="btn btn-ink w-full" disabled={sending}>
              {sending ? "Guardando." : "Cambiar contraseña"}
            </button>
          </form>
        </div>

        <aside className="space-y-4 text-sm text-muted">
          <div className="border border-rule bg-paper-2/60 p-5">
            <p className="font-semibold text-ink">Sesiones</p>
            <p className="mt-2 leading-relaxed">
              Cada vez que entrás se emite un token de acceso corto y uno de renovación. Al
              cambiar la contraseña se revocan todos los de renovación.
            </p>
          </div>
          <div className="border border-rule bg-paper-2/60 p-5">
            <p className="font-semibold text-ink">¿Olvidaste la actual?</p>
            <p className="mt-2 leading-relaxed">
              Por ahora no hay recuperación por correo: pedile a un administrador que te
              restablezca la contraseña.
            </p>
          </div>
          <Link to="/coleccion" className="inline-block font-medium link-underline text-ink">
            Volver a mi colección
          </Link>
        </aside>
      </section>
    </>
  );
}
