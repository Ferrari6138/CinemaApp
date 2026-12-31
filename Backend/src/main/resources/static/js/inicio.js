document.addEventListener('venceu', () => location.reload());
Cinema.iniciar();

// ingresso sem internet: ver sw.js
if ('serviceWorker' in navigator && window.isSecureContext) {
  const aviso = document.querySelector('[data-sem-internet]'), primeira = !navigator.serviceWorker.controller;
  navigator.serviceWorker.register('/sw.js').then(() => navigator.serviceWorker.ready).then(async () => {
    if (!aviso) return;
    const guardados = await caches.open('ingressos');
    // na primeira visita a página chegou antes do sw.js, então é guardada por aqui
    if (primeira) await guardados.add(location.pathname);
    if (await guardados.match(location.pathname)) aviso.hidden = false;
  }).catch(() => {});
}
