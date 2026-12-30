import * as THREE from 'three';

export const COR = {
  rosa: '#f5b9b0', rosaClaro: '#ffd9d2', vermelho: '#d1301a', amarelo: '#ffc93c',
  verde: '#0e5a4e', verdeFundo: '#07332d', branco: '#fffaf2', tinta: '#1c1326', azul: '#1f6f8b'
};
const FONTE = '"Big Shoulders Display", Impact, "Arial Narrow", sans-serif';

export const semMovimento = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

export function temWebGL() {
  try {
    const c = document.createElement('canvas');
    return !!(c.getContext('webgl2') || c.getContext('webgl'));
  } catch { return false; }
}

export const carregarFonte = () => document.fonts?.load('800 60px "Big Shoulders Display"').catch(() => {}) ?? Promise.resolve();

export function tela(l, a) {
  const c = document.createElement('canvas');
  c.width = l; c.height = a;
  return [c, c.getContext('2d')];
}

export function textura(c) {
  const t = new THREE.CanvasTexture(c);
  t.colorSpace = THREE.SRGBColorSpace;
  t.anisotropy = 8;
  return t;
}

/** Escreve um texto no maior tamanho que couber na largura pedida. */
export function escrever(g, texto, x, y, largura, tamanho, cor, alinhar = 'center') {
  g.textAlign = alinhar; g.textBaseline = 'alphabetic'; g.fillStyle = cor;
  do { g.font = `800 ${tamanho}px ${FONTE}`; tamanho -= 2; } while (g.measureText(texto).width > largura && tamanho > 12);
  g.fillText(texto, x, y);
}

const CARTAZES = [['#d1301a', '#ffc93c'], ['#0e5a4e', '#ffd9d2'], ['#1f6f8b', '#fffaf2'], ['#ffc93c', '#1c1326'], ['#f28fa5', '#1c1326']];

/** Cartaz do filme em canvas; sem imagem (ou se ela falhar), desenha um cartaz tipográfico. */
export function cartaz(filme, l = 400, a = 600) {
  const [c, g] = tela(l, a);
  const [fundo, letra] = CARTAZES[Number(filme.id || 0) % CARTAZES.length];
  g.fillStyle = fundo; g.fillRect(0, 0, l, a);
  g.strokeStyle = letra; g.lineWidth = l * .03;
  for (let i = 0; i < 9; i++) { g.beginPath(); g.arc(l / 2, a * .36, l * (.06 + i * .075), 0, 7); g.stroke(); }
  g.fillStyle = fundo; g.fillRect(0, a * .62, l, a);
  const palavras = filme.titulo.toUpperCase().split(' '), linhas = [''];
  for (const p of palavras) {
    if ((linhas.at(-1) + ' ' + p).trim().length > 12 && linhas.at(-1)) linhas.push(p); else linhas.push((linhas.pop() + ' ' + p).trim());
  }
  linhas.slice(0, 3).forEach((t, i) => escrever(g, t, l / 2, a * .74 + i * a * .1, l * .88, a * .11, letra));
  if (!filme.imagem) return Promise.resolve(c);
  return new Promise(ok => {
    const img = new Image();
    if (/^https?:/.test(filme.imagem)) img.crossOrigin = 'anonymous';
    img.onload = () => {
      const iw = img.naturalWidth || 200, ih = img.naturalHeight || 300, k = Math.max(l / iw, a / ih);
      try { g.drawImage(img, (l - iw * k) / 2, (a - ih * k) / 2, iw * k, ih * k); } catch { /* fica o tipográfico */ }
      ok(c);
    };
    img.onerror = () => ok(c);
    img.src = filme.imagem;
  });
}

/** Renderizador, câmera e laço de animação que só trabalha quando a cena está visível. */
export function palco(alvo, fov) {
  const r = new THREE.WebGLRenderer({antialias: true, powerPreference: 'low-power'});
  r.setPixelRatio(Math.min(devicePixelRatio, innerWidth < 700 ? 1.75 : 2));
  r.domElement.setAttribute('aria-hidden', 'true'); // tudo o que a cena faz também existe em HTML
  alvo.append(r.domElement);
  const cena = new THREE.Scene(), camera = new THREE.PerspectiveCamera(fov, 1, .05, 120);
  const p = {r, cena, camera, aoRedimensionar: null, aoQuadro: null, visivel: true, sujo: true, fim: false};
  const medir = () => {
    const l = alvo.clientWidth, a = alvo.clientHeight;
    if (!l || !a) return;
    r.setSize(l, a, false); camera.aspect = l / a;
    p.aoRedimensionar?.(l / a); camera.updateProjectionMatrix(); p.sujo = true;
  };
  p.medir = medir;
  const ro = new ResizeObserver(medir); ro.observe(alvo);
  const io = new IntersectionObserver(e => { p.visivel = e.at(-1).isIntersecting; p.sujo = true; }); io.observe(alvo);
  let antes = 0;
  const quadro = t => {
    if (p.fim) return;
    if (!alvo.isConnected) return p.destruir();
    requestAnimationFrame(quadro);
    if (!p.visivel || document.hidden) return;
    const dt = Math.min(.05, (t - antes) / 1000); antes = t;
    const mexeu = p.aoQuadro?.(t / 1000, dt);
    if (mexeu || p.sujo) { p.sujo = false; r.render(cena, camera); }
  };
  p.iniciar = () => { medir(); requestAnimationFrame(quadro); };
  p.destruir = () => {
    if (p.fim) return;
    p.fim = true; ro.disconnect(); io.disconnect();
    cena.traverse(o => {
      o.geometry?.dispose();
      for (const m of [].concat(o.material || [])) { m.map?.dispose(); m.dispose(); }
    });
    r.dispose(); r.forceContextLoss(); r.domElement.remove();
  };
  return p;
}

export const suave = k => k < .5 ? 4 * k * k * k : 1 - (-2 * k + 2) ** 3 / 2;
export { THREE };
