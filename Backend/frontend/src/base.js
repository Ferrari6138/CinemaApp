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
    const gl = c.getContext('webgl2'); // o three.js atual só usa WebGL 2
    gl?.getExtension('WEBGL_lose_context')?.loseContext(); // o navegador limita quantos podem ficar abertos
    return !!gl;
  } catch { return false; }
}

/** Aparelho que já deve começar com os materiais simples: pouca memória, poucos núcleos ou 3D desenhado pelo processador. */
export function aparelhoFraco(r) {
  if ((navigator.deviceMemory ?? 8) <= 2 || (navigator.hardwareConcurrency ?? 8) <= 2) return true;
  const gl = r.getContext(), info = gl.getExtension('WEBGL_debug_renderer_info');
  return /swiftshader|llvmpipe|software|basic render/i.test(String(info && gl.getParameter(info.UNMASKED_RENDERER_WEBGL)));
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

/**
 * Persegue 60 quadros por segundo. Quando a cena fica abaixo disso, tenta um passo por vez: menos
 * resolução, materiais simples, menos resolução de novo. O passo que não ajuda é desfeito: um celular
 * em economia de energia, por exemplo, fica preso em 30 quadros e não ganha nada perdendo qualidade.
 * Os passos que ajudaram valem por meia hora nesta aba, para a próxima página não engasgar de novo.
 */
function ritmo(r, medir, p, nome) {
  const QUADROS = 40, LENTO = 1000 / 55;
  const resolucao = k => { r.setPixelRatio(k); medir(); };
  const menos = () => { const k = r.getPixelRatio(); if (k <= .75) return null; resolucao(Math.max(.75, k * .75)); return () => resolucao(k); };
  const simples = () => p.simplificar?.() ?? null;
  const passos = [menos, simples, menos, menos, menos];
  const CHAVE = 'cine3d-' + nome, VALIDADE = 18e5;
  let n = 0, soma = 0, anterior = 0, desfazer = null, inuteis = 0, travou = false, dados = 0, ajudaram = [];
  const guardar = () => { try { sessionStorage.setItem(CHAVE, JSON.stringify({ajudaram, em: Date.now()})); } catch { /* sem armazenamento: recomeça em cada página */ } };
  return {
    retomar() {
      let antes = null;
      try { antes = JSON.parse(sessionStorage.getItem(CHAVE)); } catch { /* idem */ }
      if (!Array.isArray(antes?.ajudaram) || Date.now() - antes.em > VALIDADE) return;
      ajudaram = antes.ajudaram.filter(i => passos[i]);
      for (const i of ajudaram) passos[i]();
      dados = Math.max(-1, ...ajudaram) + 1;
      passos.splice(0, dados);
    },
    zerar() { n = soma = 0; travou = false; },
    quadro(ms) {
      if (!passos.length && !desfazer) return;
      // um quadro isolado acima de 1 s é um engasgo; dois seguidos são um aparelho que não dá conta
      if (ms > 1000 && !travou) { travou = true; return; }
      travou = ms > 1000;
      soma += ms;
      if (++n < QUADROS && soma < 3000) return;
      const media = soma / n; n = soma = 0;
      if (desfazer) {
        if (media > anterior * .92) { desfazer(); if (++inuteis === 2) passos.length = 0; }
        else { inuteis = 0; ajudaram.push(dados - 1); guardar(); }
        desfazer = null;
        return;
      }
      if (media <= LENTO) return;
      anterior = media;
      while (passos.length && !desfazer) { dados++; desfazer = passos.shift()(); }
    }
  };
}

/** Renderizador, câmera e laço de animação que só trabalha quando a cena está visível. */
export function palco(alvo, fov, {aoPerder, aoVoltar, nome = 'cena', exposicao = 1} = {}) {
  const r = new THREE.WebGLRenderer({antialias: true, powerPreference: 'low-power'});
  r.setPixelRatio(Math.min(devicePixelRatio, innerWidth < 700 ? 1.75 : 2));
  r.toneMapping = THREE.ACESFilmicToneMapping; r.toneMappingExposure = exposicao; // a resposta do filme fotográfico: brancos que não estouram
  r.domElement.setAttribute('aria-hidden', 'true'); // tudo o que a cena faz também existe em HTML
  alvo.append(r.domElement);
  const cena = new THREE.Scene(), camera = new THREE.PerspectiveCamera(fov, 1, .05, 120);
  const p = {r, cena, camera, aoRedimensionar: null, aoQuadro: null, visivel: true, sujo: true, fim: false, perdido: false};
  let antes = 0, seguidos = false;
  const medir = () => {
    const l = alvo.clientWidth, a = alvo.clientHeight;
    if (!l || !a) return;
    r.setSize(l, a, false); camera.aspect = l / a;
    p.aoRedimensionar?.(l / a); camera.updateProjectionMatrix(); p.sujo = true;
    if (seguidos && !p.perdido) r.render(cena, camera); // mudar o tamanho apaga o canvas: redesenha antes de aparecer
  };
  p.medir = medir;
  const ro = new ResizeObserver(medir); ro.observe(alvo);
  const io = new IntersectionObserver(e => { p.visivel = e.at(-1).isIntersecting; p.sujo = true; }); io.observe(alvo);
  // a placa de vídeo pode derrubar a cena (aba em segundo plano, memória cheia); o three.js a refaz quando ela volta
  r.domElement.addEventListener('webglcontextlost', e => { if (p.fim) return; e.preventDefault(); p.perdido = true; r.domElement.hidden = true; aoPerder?.(); });
  r.domElement.addEventListener('webglcontextrestored', () => { if (p.fim) return; p.perdido = false; r.domElement.hidden = false; r.shadowMap.needsUpdate = true; p.aoRefazer?.(); medir(); aoVoltar?.(); });
  const passo = ritmo(r, medir, p, nome);
  const quadro = t => {
    if (p.fim) return;
    if (!alvo.isConnected) return p.destruir();
    requestAnimationFrame(quadro);
    if (!p.visivel || document.hidden || p.perdido) { seguidos = false; passo.zerar(); return; }
    const ms = t - antes, dt = Math.min(.1, ms / 1000); antes = t;
    const mexeu = p.aoQuadro?.(t / 1000, dt);
    if (mexeu || p.sujo) { p.sujo = false; r.render(cena, camera); if (seguidos) passo.quadro(ms); seguidos = true; } else seguidos = false;
  };
  p.iniciar = () => { passo.retomar(); medir(); requestAnimationFrame(quadro); };
  p.destruir = () => {
    if (p.fim) return;
    p.fim = true; ro.disconnect(); io.disconnect();
    cena.traverse(o => {
      o.geometry?.dispose();
      for (const m of [].concat(o.material || [])) { m.map?.dispose(); m.bumpMap?.dispose(); m.dispose(); }
    });
    r.dispose(); r.forceContextLoss(); r.domElement.remove();
  };
  return p;
}

export const suave = k => k < .5 ? 4 * k * k * k : 1 - (-2 * k + 2) ** 3 / 2;
export { THREE };
