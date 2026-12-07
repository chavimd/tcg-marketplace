// Medición de rendimiento y pruebas de seguridad básicas contra el gateway local.
const BASE = process.env.BASE || "http://localhost:8080";
const out = { fecha: new Date().toISOString(), base: BASE, rendimiento: [], seguridad: [] };

const pct = (arr, p) => { const s = [...arr].sort((a, b) => a - b); return s[Math.min(s.length - 1, Math.floor(s.length * p))]; };

async function login(username, password) {
  const r = await fetch(BASE + "/api/auth/login", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ username, password }) });
  const j = await r.json().catch(() => ({}));
  return { status: r.status, token: j.accessToken };
}

async function carga(nombre, path, { total = 500, concurrencia = 20, headers = {} } = {}) {
  const lat = []; let ok = 0, err = 0; const estados = {};
  let i = 0; const t0 = performance.now();
  async function worker() {
    while (i < total) {
      i++;
      const t = performance.now();
      try {
        const r = await fetch(BASE + path, { headers });
        await r.arrayBuffer();
        estados[r.status] = (estados[r.status] || 0) + 1;
        if (r.status < 400) ok++; else err++;
      } catch { err++; estados.red = (estados.red || 0) + 1; }
      lat.push(performance.now() - t);
    }
  }
  await Promise.all(Array.from({ length: concurrencia }, worker));
  const seg = (performance.now() - t0) / 1000;
  const f = (x) => Math.round(x * 10) / 10;
  out.rendimiento.push({ nombre, path, peticiones: total, concurrencia, exitosas: ok, errores: err, disponibilidad_pct: f(100 * ok / total), throughput_rps: f(total / seg), latencia_ms: { media: f(lat.reduce((a, b) => a + b, 0) / lat.length), p50: f(pct(lat, 0.5)), p95: f(pct(lat, 0.95)), p99: f(pct(lat, 0.99)), max: f(Math.max(...lat)) }, estados });
}

function prueba(nombre, esperado, obtenido, nota = "") {
  out.seguridad.push({ nombre, esperado, obtenido, resultado: String(obtenido) === String(esperado) || (Array.isArray(esperado) && esperado.includes(obtenido)) ? "OK" : "REVISAR", nota });
}

const s = await login("bob", "password123");
const auth = s.token ? { Authorization: "Bearer " + s.token } : {};

// ---- Rendimiento
await carga("Salud del gateway", "/actuator/health");
await carga("Listar juegos", "/api/games");
await carga("Catálogo de cartas (página de 20)", "/api/cards?page=0&size=20");
await carga("Búsqueda de cartas", "/api/cards?q=pikachu&size=20");
await carga("Productos de la tienda", "/api/products");
await carga("Publicaciones", "/api/publications");
if (s.token) await carga("Carrito (autenticado)", "/api/cart", { headers: auth });

// ---- Seguridad
const get = async (path, headers = {}, method = "GET", body) => { const r = await fetch(BASE + path, { method, headers, body }); await r.arrayBuffer(); return r; };
prueba("Carrito sin token", 401, (await get("/api/cart")).status);
prueba("Panel admin sin token", 401, (await get("/api/admin/metrics")).status);
prueba("Trueques sin token", 401, (await get("/api/trades")).status);
prueba("Token falsificado (firma inválida)", 401, (await get("/api/cart", { Authorization: "Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJib2IiLCJyb2wiOiJBRE1JTiJ9.firmafalsa" })).status);
prueba("Token con alg=none", 401, (await get("/api/cart", { Authorization: "Bearer eyJhbGciOiJub25lIn0.eyJzdWIiOiJib2IiLCJyb2wiOiJBRE1JTiJ9." })).status);
if (s.token) prueba("Usuario CLIENTE en panel admin", [401, 403], (await get("/api/admin/metrics", auth)).status, "debe negar el acceso");
const sqli = await get("/api/cards?q=" + encodeURIComponent("' OR '1'='1' --"));
prueba("Inyección SQL en búsqueda no provoca error 500", 200, sqli.status);
const xss = await get("/api/cards?q=" + encodeURIComponent("<script>alert(1)</script>"));
prueba("Texto con <script> en búsqueda no provoca error 500", 200, xss.status);
const cors = await fetch(BASE + "/api/games", { headers: { Origin: "http://sitio-malicioso.example" } });
prueba("CORS rechaza un origen no permitido", "ninguno", cors.headers.get("access-control-allow-origin") || "ninguno");
const cabeceras = (await get("/api/games")).headers;
out.cabeceras_http = Object.fromEntries(["x-content-type-options", "x-frame-options", "strict-transport-security", "content-security-policy", "cache-control"].map((h) => [h, cabeceras.get(h) || "(no presente)"]));
// Límite de peticiones en login: usuario inexistente, 14 intentos seguidos
const codigos = [];
for (let n = 0; n < 14; n++) codigos.push((await login("usuario_inexistente_prueba", "x")).status);
out.limite_login_codigos = codigos;
prueba("Límite de peticiones en login (aparece 429)", true, codigos.includes(429));

console.log(JSON.stringify(out, null, 2));
