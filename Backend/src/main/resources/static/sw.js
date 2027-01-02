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

const demorou = () => new Promise((_, falhou) => setTimeout(falhou, ESPERA));

/** Rede primeiro. Com uma cópia guardada, um sinal fraco não segura a pessoa: depois de 5 s vale a cópia. */
async function redeOuCopia(rede, copia) {
  if (!copia) return rede;
  try { return await Promise.race([rede, demorou()]); } catch { rede.catch(() => {}); return copia; }
}

// a cópia é gravada em paralelo: sem espaço no aparelho, a página abre do mesmo jeito
const copiar = (e, tarefa) => e.waitUntil(tarefa.catch(() => {}));

async function pagina(e, url) {
  if (!ehIngresso(url)) return fetch(e.request).catch(() => caches.match('/sem-internet.html'));
  const copia = await caches.open(INGRESSOS).then(c => c.match(url.pathname)).catch(() => null);
  const rede = fetch(e.request).then(r => { copiar(e, guardar(url, r.clone())); return r; });
  copiar(e, rede);
  return redeOuCopia(rede, copia).catch(() => caches.match('/sem-internet.html'));
}

async function base(e, url) {
  const copia = await caches.open(SITE).then(c => c.match(url.pathname)).catch(() => null);
  const rede = fetch(e.request).then(r => {
    if (r.ok) { const nova = r.clone(); copiar(e, caches.open(SITE).then(c => c.put(url.pathname, nova))); }
    return r;
  });
  copiar(e, rede);
  return redeOuCopia(rede, copia);
}

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (url.origin !== location.origin) return;
  if (e.request.method !== 'GET') {
    // entrar, sair ou excluir a conta: nada de uma pessoa pode sobrar para a próxima
    if (/^\/auth\/|^\/usuarios\/excluir-conta$/.test(url.pathname)) e.waitUntil(caches.delete(INGRESSOS));
    // cancelar: só esse ingresso e a lista deixam de valer
    const id = /^\/reservas\/(\d+)\/cancelar$/.exec(url.pathname)?.[1];
    if (id) e.waitUntil(caches.open(INGRESSOS).then(c => Promise.all([c.delete(`/reservas/${id}/ingresso`), c.delete('/reservas/minhas')])));
    return;
  }
  if (e.request.mode === 'navigate') e.respondWith(pagina(e, url));
  else if (BASE.includes(url.pathname)) e.respondWith(base(e, url));
});
