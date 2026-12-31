/* Deixa o ingresso abrir sem internet. A rede sempre vem primeiro: a cópia só aparece quando ela falha. */
const SITE = 'site-1', INGRESSOS = 'ingressos', LIMITE = 10, ESPERA = 5000;
const BASE = ['/sem-internet.html', '/css/cinema.css', '/js/cinema.js', '/js/inicio.js', '/favicon.svg',
  '/fontes/big-shoulders.woff2', '/fontes/instrument-sans.woff2'];
const ehIngresso = url => /^\/reservas\/(minhas|\d+\/ingresso)$/.test(url.pathname);

self.addEventListener('install', e => e.waitUntil(caches.open(SITE).then(c => c.addAll(BASE)).then(() => self.skipWaiting())));
self.addEventListener('activate', e => e.waitUntil((async () => {
  for (const nome of await caches.keys()) if (nome !== SITE && nome !== INGRESSOS) await caches.delete(nome);
  await self.clients.claim();
})()));

async function guardar(url, resposta) {
  if (!resposta.ok || resposta.redirected) return;
  const c = await caches.open(INGRESSOS);
  await c.delete(url.pathname); // volta para o fim da fila
  await c.put(url.pathname, resposta);
  for (const velho of (await c.keys()).slice(0, -LIMITE)) await c.delete(velho);
}

async function pagina(pedido, url) {
  const copia = ehIngresso(url) ? await caches.open(INGRESSOS).then(c => c.match(url.pathname)) : null;
  const rede = fetch(pedido).then(async r => { if (ehIngresso(url)) await guardar(url, r.clone()); return r; });
  try {
    if (!copia) return await rede;
    // sinal fraco na porta do cinema: não vale esperar muito tendo o ingresso guardado
    return await Promise.race([rede, new Promise((_, falhou) => setTimeout(falhou, ESPERA))]);
  } catch {
    rede.catch(() => {});
    return copia ?? caches.match('/sem-internet.html');
  }
}

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (url.origin !== location.origin) return;
  if (e.request.method !== 'GET') {
    // entrar, sair, mudar a conta ou cancelar: nada de uma pessoa pode sobrar para a próxima
    if (/^\/(auth|usuarios)\/|\/cancelar$/.test(url.pathname)) e.waitUntil(caches.delete(INGRESSOS));
    return;
  }
  if (e.request.mode === 'navigate') e.respondWith(pagina(e.request, url));
  else if (BASE.includes(url.pathname)) e.respondWith(fetch(e.request).then(r => {
    // copia em paralelo: a página não espera por isso
    if (r.ok) { const copia = r.clone(); e.waitUntil(caches.open(SITE).then(c => c.put(url.pathname, copia))); }
    return r;
  }).catch(() => caches.match(url.pathname).then(r => r ?? Response.error())));
});
