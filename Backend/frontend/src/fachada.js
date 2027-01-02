import {THREE, COR, palco, cartaz, tela, textura, escrever, semMovimento, suave, carregarFonte, aparelhoFraco} from './base.js';
import {mergeGeometries} from 'three/addons/utils/BufferGeometryUtils.js';
import * as T from './texturas.js';

/** Calçada portuguesa em ondas: cada pedrinha tem o seu tom, e o rejunte é mais fundo. Devolve cor e relevo. */
function calcada() {
  const N = 512, P = 40, cor = [], alto = [];
  const pedra = (u, v) => {
    const y = v * P, j = Math.floor(y), x = u * P + (T.acaso(j, 5) - .5) * .5, i = Math.floor(x), a = T.acaso((i + P) % P, j);
    const borda = Math.min(x - i, 1 - x + i, y - j, 1 - y + j), junta = Math.min(1, borda * 7), cx = (i + .5) / P, cy = (j + .5) / P;
    const k = cy * 4 - Math.sin(cx * Math.PI * 4) * .3, preta = k - Math.floor(k) < .5;
    return [preta, a, junta];
  };
  const c = T.pontos(N, N, (u, v) => { const [preta, a, junta] = pedra(u, v), k = (.35 + .65 * junta) * (.8 + a * .3); return (preta ? [.17, .15, .2] : [.86, .8, .73]).map(q => Math.min(1, q * k)); });
  const b = T.pontos(N, N, (u, v) => { const [, a, junta] = pedra(u, v); return junta * (.7 + a * .3); });
  const t = textura(c); t.wrapS = t.wrapT = THREE.RepeatWrapping;
  return [t, T.relevo(b)];
}

// O céu de cada hora do cinema. Entre uma hora e outra, as cores se misturam.
const TARDE = {faixas: [[13, 58, 78], [52, 128, 138], [214, 168, 138], [250, 158, 112], [236, 112, 92]], nuvem: [[255, 190, 162], [118, 112, 138]], sol: ['#ffb27a', 2.2], lado: [-13, 9, 15], ceu: ['#cfe0ea', '#7a4a50', 1.5], acesa: 1, predio: ['#2d6f7c', '#a98a86'], estrelas: 0};
const NOITE = {faixas: [[5, 18, 32], [10, 36, 54], [26, 58, 76], [54, 66, 86], [78, 62, 80]], nuvem: [[56, 76, 98], [24, 40, 58]], sol: ['#9fc4e6', .55], lado: [8, 14, 12], ceu: ['#6c8db0', '#4a2f3c', .75], acesa: 1.15, predio: ['#0f2b3c', '#2c3446'], estrelas: 1};
const MANHA = {faixas: [[48, 104, 130], [128, 170, 178], [240, 200, 178], [253, 204, 166], [250, 176, 152]], nuvem: [[255, 222, 204], [170, 160, 176]], sol: ['#ffc79e', 1.9], lado: [14, 8, 14], ceu: ['#dbe8ee', '#8a5f60', 1.5], acesa: .6, predio: ['#5d97a2', '#c9aaa2'], estrelas: 0};
const DIA = {faixas: [[30, 120, 152], [86, 168, 186], [156, 206, 210], [222, 226, 208], [248, 220, 196]], nuvem: [[255, 253, 246], [190, 208, 214]], sol: ['#fff0d6', 3.1], lado: [7, 16, 13], ceu: ['#e4f3f6', '#a07c72', 1.9], acesa: .16, predio: ['#7fb0b8', '#cdbfb4'], estrelas: 0};
const HORAS = [[0, NOITE], [5, NOITE], [6.3, MANHA], [8.5, DIA], [15.5, DIA], [17.6, TARDE], [18.7, TARDE], [20, NOITE], [24, NOITE]];
/** hora de 0 a 24, com fração. */
export function ceuDaHora(hora) {
  const n = Math.max(1, HORAS.findIndex(([h]) => h >= hora)), [h1, a] = HORAS[n - 1], [h2, b] = HORAS[n], k = Math.max(0, Math.min(1, (hora - h1) / (h2 - h1)));
  const entre = (x, y) => typeof x === 'number' ? x + (y - x) * k : typeof x === 'string' ? '#' + new THREE.Color(x).lerp(new THREE.Color(y), k).getHexString() : x.map((v, i) => entre(v, y[i]));
  return Object.fromEntries(Object.keys(a).map(c => [c, entre(a[c], b[c])]));
}

/** Céu com nuvens; no fim do dia, elas se acendem por baixo com o sol que já se pôs. */
function pintarCeu(m) {
  const faixas = [0, .4, .62, .8, 1].map((v, i) => [v, m.faixas[i]]);
  const c = T.pontos(1024, 512, (u, v) => {
    const n = faixas.findIndex(f => f[0] >= v) || 1, [a, x] = faixas[n - 1], [b, y] = faixas[n], k = (v - a) / (b - a), base = x.map((q, i) => q + (y[i] - q) * k);
    const densa = T.ruido(u * 1.5, v * 4.2) * .65 + T.ruido(u * 4 + .3, v * 11) * .35, nuvem = Math.max(0, Math.min(1, (densa - .47) * 5)) * Math.min(1, v * 2.2);
    const embaixo = Math.max(0, Math.min(1, (densa - T.ruido(u * 1.5, v * 4.2 + .05)) * 5 + .55)), [luz, sombra] = m.nuvem;
    return base.map((q, i) => (q + ((sombra[i] + (luz[i] - sombra[i]) * embaixo) - q) * nuvem * .8) / 255);
  });
  if (m.estrelas > .05) { const g = c.getContext('2d'); for (let i = 0; i < 260; i++) { const y = T.acaso(i, 41) ** 1.4 * 330; g.fillStyle = `rgba(255,246,224,${m.estrelas * (1 - y / 360) * (.25 + T.acaso(i, 42) * .75)})`; g.beginPath(); g.arc(T.acaso(i, 40) * 1024, y, .5 + T.acaso(i, 43) * .7, 0, 7); g.fill(); } }
  return textura(c);
}

/** Prédio ao longe: concreto na bruma. Quanto mais tarde, mais janelas acesas. */
function predio(semente, m) {
  const [c, g] = tela(128, 256), acesas = ['#ffd48a', '#ffe7b8', '#ffc06a'], corte = 1 - .26 * Math.min(1, m.acesa);
  const d = g.createLinearGradient(0, 0, 0, 256); d.addColorStop(0, m.predio[0]); d.addColorStop(1, m.predio[1]); g.fillStyle = d; g.fillRect(0, 0, 128, 256);
  for (let y = 0; y < 16; y++) {
    g.fillStyle = 'rgba(8,38,48,.2)'; g.fillRect(0, y * 16 + 14, 128, 2);
    for (let x = 0; x < 8; x++) { const a = T.acaso(x + semente * 13, y + semente * 7), luz = a > corte; g.fillStyle = luz ? acesas[a * 97 % 3 | 0] : `rgba(10,42,54,${.35 + a * .3})`; g.fillRect(x * 16 + 4, y * 16 + 4, 8, 8); if (luz && a < .87) { g.fillStyle = 'rgba(120,60,30,.35)'; g.fillRect(x * 16 + 4, y * 16 + 4, 4, 8); } }
  }
  return textura(c);
}

/** Cacho de flores de ipê, com o fundo transparente. */
function cacho() {
  const [c, g] = tela(256, 256);
  for (let i = 0; i < 95; i++) {
    const a = i * 2.4, d = Math.sqrt(T.acaso(i, 1)) * 98, x = 128 + Math.cos(a) * d, y = 128 + Math.sin(a) * d, t = 13 + T.acaso(i, 2) * 9, k = i / 95;
    for (let p = 0; p < 5; p++) {
      const b = p * 1.257 + a; g.fillStyle = `hsl(${40 + T.acaso(i, 3) * 8} 100% ${38 + k * 24 + p * 1.5}%)`;
      g.beginPath(); g.ellipse(x + Math.cos(b) * t * .5, y + Math.sin(b) * t * .5, t * .52, t * .36, b, 0, 7); g.fill();
    }
    g.fillStyle = '#b8670c'; g.beginPath(); g.arc(x, y, t * .15, 0, 7); g.fill();
  }
  return textura(c);
}

/** Quantas pessoas cabem na fila sem tapar os cartazes. */
const FILA_MAXIMA = 14;

function letreiro(l, a) {
  const [c, g] = tela(l, a), t = textura(c);
  return {t, escreva(cima, baixo) {
    // acrílico leitoso, mais claro onde ficam as lâmpadas de dentro, com trilhos para encaixar as letras
    g.fillStyle = '#fff3d6'; g.fillRect(0, 0, l, a);
    for (let i = 0; i < 5; i++) { const x = l * (i + .5) / 5, d = g.createRadialGradient(x, a / 2, 0, x, a / 2, l * .16); d.addColorStop(0, 'rgba(255,255,250,.95)'); d.addColorStop(1, 'rgba(255,255,250,0)'); g.fillStyle = d; g.fillRect(0, 0, l, a); }
    for (let y = a * .1; y < a; y += a * .2) { g.fillStyle = 'rgba(120,84,50,.4)'; g.fillRect(0, y, l, 3); g.fillStyle = 'rgba(255,255,255,.8)'; g.fillRect(0, y + 3, l, 2); }
    g.fillStyle = 'rgba(120,84,50,.22)'; for (let x = l / 4; x < l - 9; x += l / 4) g.fillRect(x, 0, 3, a);
    escrever(g, cima, l / 2 + 4, a * .58 + 5, l * .92, a * .58, 'rgba(90,50,30,.28)');
    escrever(g, cima, l / 2, a * .58, l * .92, a * .58, '#1c1326');
    escrever(g, baixo, l / 2, a * .9, l * .92, a * .26, '#c2270f');
    t.needsUpdate = true;
  }};
}

/** Fachada de um cinema de rua. op: {filmes: [{id, titulo, imagem, horario}], hora, chegando, aoAbrir(id)} */
export async function fachada(alvo, op) {
  await carregarFonte();
  const p = palco(alvo, 40, {...op, nome: 'fachada', exposicao: 1.05}), {cena, camera, r} = p, parado = semMovimento(), filmes = op.filmes;
  r.shadowMap.enabled = true; r.shadowMap.type = THREE.PCFSoftShadowMap; r.shadowMap.autoUpdate = false;

  const momento = ceuDaHora(op.hora ?? 18);

  // cada material físico tem o seu par simples, para aparelhos que não dão conta
  const pares = new Map();
  let fisicos = !aparelhoFraco(r);
  const material = (cor, aspero = .8, {metal = 0, map = null, relevo = null, forca = 1, ...extra} = {}) => {
    const rico = new THREE.MeshStandardMaterial({color: cor, roughness: aspero, metalness: metal, map, bumpMap: relevo, bumpScale: forca, ...extra}), leve = new THREE.MeshLambertMaterial({color: cor, map, ...extra});
    pares.set(rico, leve); pares.set(leve, rico);
    return fisicos ? rico : leve;
  };
  const trocarMateriais = () => { cena.traverse(o => { if (pares.has(o.material)) o.material = pares.get(o.material); }); fisicos = !fisicos; r.domElement.dataset.materiais = fisicos ? 'fisicos' : 'simples'; p.sujo = true; };
  p.simplificar = () => { if (!fisicos) return null; trocarMateriais(); return trocarMateriais; };
  r.domElement.dataset.materiais = fisicos ? 'fisicos' : 'simples';
  // o que tem luz própria não passa pela curva do filme: a cor do cartaz é a cor do cartaz
  const basico = (cor, extra) => new THREE.MeshBasicMaterial({color: cor, toneMapped: false, ...extra});
  // de dia, as luzes do cinema quase não se notam
  const soma = (cor, map, opacity = 1) => basico(cor, {map, opacity: opacity * (.12 + .88 * momento.acesa), transparent: true, blending: THREE.AdditiveBlending, depthWrite: false});
  const add = (g, m, x = 0, y = 0, z = 0) => { const o = new THREE.Mesh(g, m); o.position.set(x, y, z); o.castShadow = o.receiveShadow = !m.isMeshBasicMaterial; cena.add(o); return o; };
  const caixa = (l, a, f, m, x, y, z) => add(new THREE.BoxGeometry(l, a, f), m, x, y, z);
  const luzRedonda = T.brilho(), leque = T.facho();
  const luzEm = (l, a, m, x, y, z, deitada) => { const g = new THREE.PlaneGeometry(l, a); if (deitada) g.rotateX(-Math.PI / 2); return add(g, m, x, y, z); };

  // céu e cidade
  cena.background = pintarCeu(momento);
  const refletir = () => {
    const mini = new THREE.Scene(), pm = new THREE.PMREMGenerator(r), bola = new THREE.Mesh(new THREE.SphereGeometry(20, 24, 12), new THREE.MeshBasicMaterial({map: cena.background, side: THREE.BackSide})), chao = new THREE.Mesh(new THREE.CircleGeometry(19, 12).rotateX(-Math.PI / 2), new THREE.MeshBasicMaterial({color: '#4a3d48'}));
    chao.position.y = -2; mini.add(bola, chao); cena.environment = pm.fromScene(mini, .04).texture; cena.environmentIntensity = .55; pm.dispose(); bola.geometry.dispose(); chao.geometry.dispose();
  };
  refletir(); p.aoRefazer = () => { refletir(); p.sujo = true; };
  const cidade = [0, 1, 2].map(i => basico('#ffffff', {map: predio(i, momento)}));
  [[-15, 11], [-11.6, 14], [11.4, 12.5], [15, 9.5], [19, 13], [-19.5, 9], [-23, 12], [23, 10.5]].forEach(([x, a], i) => {
    add(new THREE.BoxGeometry(3.4, a, 2), cidade[i % 3], x, a / 2, -7 - i % 2);
    if (i % 3 === 0) add(new THREE.CylinderGeometry(.03, .03, 1.8, 5), basico('#27515c'), x, a + .9, -7);
  });
  luzEm(60, 9, soma('#ff9f78', luzRedonda, .4), 0, 1.5, -5.6);

  // prédio, com um vão de verdade na entrada
  const reboco = T.relevo(T.pontos(256, 256, (u, v) => T.ruido(u * 3, v * 3) * .5 + T.acaso(u * 256 | 0, v * 256 | 0) * .35)), usada = T.parede(1, 1);
  const rosa = material(COR.rosa, .92, {map: usada, relevo: reboco, forca: 1.4}), claro = material('#fff0e6', .8, {map: usada, relevo: reboco, forca: .6}), verde = material('#0c5a4d', .28), vermelho = material('#c4230f', .32, {metal: .15}), latao = material('#e2ac48', .36, {metal: .55});
  for (const s of [-1, 1]) caixa(6.8, 7.4, 2, rosa, s * 6.6, 3.7, -1);
  caixa(6.4, 4.25, 2, rosa, 0, 5.275, -1); caixa(20.4, .35, 2.3, claro, 0, 7.5, -1); caixa(20.2, .12, 2.15, claro, 0, 7.2, -1);
  caixa(11, 1.5, 1.8, rosa, 0, 8.3, -1); caixa(11.3, .25, 2, claro, 0, 9.1, -1);
  caixa(6.4, 1.3, 1.6, rosa, 0, 9.8, -1); caixa(6.7, .25, 1.8, claro, 0, 10.5, -1);
  for (let i = -3; i <= 3; i++) { caixa(.26, 5.6 - Math.abs(i) * .5, .5, claro, i * .72, 8.2 - Math.abs(i) * .25, .1); caixa(.12, 5.6 - Math.abs(i) * .5, .56, claro, i * .72, 8.24 - Math.abs(i) * .25, .1); }
  for (const s of [-1, 1]) {
    caixa(6.8, 1, 2.1, verde, s * 6.6, .5, -.96); caixa(6.84, .07, 2.16, latao, s * 6.6, 1.03, -.96);
    for (let i = 1; i < 6; i++) caixa(.03, .96, .02, material('#06352d', .4), s * 3.2 + s * i * 1.13, .5, .095);
    for (let i = 0; i < 3; i++) caixa(6.7, .05, .06, claro, s * 6.6, 6.6 + i * .16, .02);
  }
  // janelas redondas, acesas por dentro
  const [cj, gj] = tela(128, 128), gd = gj.createRadialGradient(64, 78, 6, 64, 64, 66); gd.addColorStop(0, '#fff2c4'); gd.addColorStop(.6, '#ffc873'); gd.addColorStop(1, '#b96a2e'); gj.fillStyle = gd; gj.fillRect(0, 0, 128, 128);
  gj.fillStyle = 'rgba(150,60,40,.5)'; gj.fillRect(0, 0, 26, 128); gj.fillRect(102, 0, 26, 128);
  const janela = basico(new THREE.Color('#ffffff').multiplyScalar(.45 + .55 * Math.min(1, momento.acesa)), {map: textura(cj)}), halo = soma('#ffa95c', luzRedonda, .55);
  for (const s of [-1, 1]) for (let i = 0; i < 3; i++) {
    const x = s * (4.6 + i * 2.15);
    add(new THREE.TorusGeometry(.54, .09, 8, 32), claro, x, 5.7, .04); add(new THREE.CircleGeometry(.5, 32), janela, x, 5.7, .02);
    caixa(.96, .05, .05, claro, x, 5.7, .05); caixa(.05, .96, .05, claro, x, 5.7, .05); luzEm(2.2, 2.2, halo, x, 5.7, .12);
  }
  // luz rasante subindo pela parede
  const subindo = soma('#ff9d5a', leque, .5);
  for (const s of [-1, 1]) for (let i = 0; i < 4; i++) luzEm(1.9, 3.1, subindo, s * (3.55 + i * 2.15), 5.55, .015);
  const nasAletas = soma('#ffb978', leque, .75);
  for (let i = -3; i < 3; i++) luzEm(.95, 4.4, nasAletas, (i + .5) * .72, 7.25, .02);
  for (const s of [-1, 1]) luzEm(2.6, 1.9, subindo, s * 3.9, 8.45, -.08);

  // saguão: piso, balcão da pipoca, cartazes e lustre, vistos pelas portas de vidro
  const [cs, gs] = tela(512, 256);
  { const d = gs.createLinearGradient(0, 0, 0, 256); d.addColorStop(0, '#ffdf9e'); d.addColorStop(.6, '#d98d4b'); d.addColorStop(1, '#7c3a22'); gs.fillStyle = d; gs.fillRect(0, 0, 512, 256);
    for (let i = 0; i < 17; i++) { gs.fillStyle = 'rgba(90,30,16,.28)'; gs.fillRect(i * 32, 0, 3, 256); }
    for (const x of [26, 422]) { gs.fillStyle = '#8f1509'; gs.fillRect(x, 60, 64, 196); gs.fillStyle = '#5c0c06'; for (let i = 0; i < 6; i++) gs.fillRect(x + i * 11, 60, 4, 196); }
    gs.fillStyle = '#0c4f44'; gs.fillRect(130, 68, 252, 76); [0, 1, 2, 3].forEach(i => { gs.fillStyle = '#ffeec2'; gs.fillRect(140 + i * 60, 78, 52, 56); gs.fillStyle = '#b5432b'; for (let k = 0; k < 4; k++) gs.fillRect(146 + i * 60, 90 + k * 10, 26 + k * 5 % 14, 4); });
  }
  add(new THREE.PlaneGeometry(6.4, 3.15), basico('#ffffff', {map: textura(cs)}), 0, 1.575, -3.4);
  add(new THREE.PlaneGeometry(6.4, 3.6).rotateX(-Math.PI / 2), basico('#8c2a1a'), 0, .01, -1.6); luzEm(6, 3.4, soma('#ff9e58', luzRedonda, .6), 0, .02, -1.6, true);
  add(new THREE.PlaneGeometry(6.4, 3.6).rotateX(Math.PI / 2), basico('#f3c07a'), 0, 3.14, -1.6);
  for (const s of [-1, 1]) add(new THREE.PlaneGeometry(3.6, 3.15).rotateY(-s * Math.PI / 2), basico('#c98048'), s * 3.19, 1.575, -1.6);
  add(new THREE.BoxGeometry(2.6, .95, .5), basico('#a3240f'), 0, .48, -2.7); add(new THREE.BoxGeometry(2.7, .06, .6), basico('#ffd27d'), 0, .98, -2.7);
  for (const s of [-1, 1]) { add(new THREE.BoxGeometry(.6, .7, .4), basico('#ffe9ad'), s * .85, 1.36, -2.75); add(new THREE.BoxGeometry(.66, .12, .46), basico('#c4230f'), s * .85, 1.75, -2.75); }
  add(new THREE.SphereGeometry(.24, 14, 10), basico('#fff3cf'), -1.55, 2.6, -1.7); add(new THREE.SphereGeometry(.24, 14, 10), basico('#fff3cf'), 1.55, 2.6, -1.7);
  for (const x of [-1.55, 1.55]) luzEm(2, 2, soma('#ffb866', luzRedonda, .8), x, 2.6, -1.4);

  // portas de vidro com moldura verde
  const vidraca = fisicos ? new THREE.MeshStandardMaterial({color: '#ffd9a0', roughness: .06, metalness: .2, transparent: true, opacity: .16, depthWrite: false}) : basico('#ffd9a0', {transparent: true, opacity: .1, depthWrite: false});
  caixa(6.5, .16, .24, verde, 0, 2.86, .06); caixa(6.6, .08, .3, latao, 0, 3.0, .06);
  for (const s of [-1, 1]) {
    caixa(.14, 2.9, .24, verde, s * 3.18, 1.45, .06);
    for (let i = 0; i < 2; i++) {
      const x = s * (1.5 + i * 1.12);
      for (const k of [-1, 1]) caixa(.13, 2.72, .1, verde, x + k * .47, 1.4, .1);
      caixa(.82, .13, .1, verde, x, 2.7, .1); caixa(.82, .5, .1, verde, x, .29, .1); caixa(.8, .2, .02, latao, x, .26, .16);
      add(new THREE.PlaneGeometry(.82, 2.1), vidraca, x, 1.59, .1);
      add(new THREE.CylinderGeometry(.022, .022, .9, 8), latao, x - s * .4, 1.35, .22);
    }
  }

  // bilheteria
  const oito = (cima, baixo, a, m, y) => { const o = add(new THREE.CylinderGeometry(cima, baixo, a, 8, 1), m, 0, y, .85); o.rotation.y = Math.PI / 8; return o; };
  vermelho.flatShading = pares.get(vermelho).flatShading = false;
  const esmalte = material('#c4230f', .3, {metal: .15, flatShading: true}), latao8 = material('#e2ac48', .36, {metal: .55, flatShading: true});
  oito(.8, .8, .12, latao8, .06); oito(.76, .76, .88, esmalte, .54); oito(.84, .84, .07, latao8, 1.01);
  const redoma = oito(.72, .72, 1.12, vidraca, 1.6); redoma.castShadow = false;
  for (let i = 0; i < 8; i++) { const a = i * Math.PI / 4 + Math.PI / 8; caixa(.045, 1.14, .045, latao, Math.sin(a) * .72, 1.6, .85 + Math.cos(a) * .72).rotation.y = a; }
  oito(.86, .86, .1, latao8, 2.2); oito(.5, .92, .3, esmalte, 2.4); oito(.14, .14, .16, latao8, 2.62);
  // quem vende os ingressos: paletó da casa, cabelo preso e quepe
  const pele = material('#8a5a3c', .7), paleto = material('#8f1509', .8), cabelo = material('#1c1110', .9);
  add(new THREE.CapsuleGeometry(.17, .22, 6, 16).scale(1.15, 1, .75), paleto, 0, 1.2, .85); add(new THREE.CylinderGeometry(.05, .06, .12, 10), pele, 0, 1.48, .85);
  add(new THREE.SphereGeometry(.12, 20, 16).scale(.92, 1.14, 1), pele, 0, 1.62, .86); add(new THREE.SphereGeometry(.128, 20, 16).scale(.96, 1.1, 1), cabelo, 0, 1.645, .835);
  add(new THREE.CylinderGeometry(.1, .11, .07, 16), paleto, 0, 1.77, .85); luzEm(1.7, 1.7, soma('#ffc27a', luzRedonda, .4), 0, 1.75, .6);

  // marquise com o letreiro
  const forma = new THREE.Shape([[-3.9, 0], [3.9, 0], [3.1, 2.7], [-3.1, 2.7]].map(q => new THREE.Vector2(...q)));
  const marq = add(new THREE.ExtrudeGeometry(forma, {depth: 1.75, bevelEnabled: true, bevelSize: .05, bevelThickness: .05, bevelSegments: 3}).rotateX(Math.PI / 2), vermelho, 0, 5.05, .02); marq.receiveShadow = false;
  const frente = letreiro(1240, 280), painel = add(new THREE.PlaneGeometry(5.9, 1.33), basico('#ffffff', {map: frente.t}), 0, 4.17, 2.785);
  for (const y of [3.47, 4.87]) caixa(6.05, .05, .06, latao, 0, y, 2.79);
  for (const s of [-1, 1]) {
    const lado = letreiro(560, 280); lado.escreva('CINE', 'APP'); const len = Math.hypot(.8, 2.7);
    const o = add(new THREE.PlaneGeometry(len - .25, 1.33), basico('#ffffff', {map: lado.t}), s * 3.565, 4.17, 1.4); o.rotation.y = s * Math.atan2(2.7, .8);
  }
  // o teto da marquise é forrado de lâmpadas, como nos cinemas antigos
  const forro = tela(256, 128); forro[1].fillStyle = '#a85a26'; forro[1].fillRect(0, 0, 256, 128);
  for (let y = 0; y < 4; y++) for (let x = 0; x < 8; x++) { const cx = x * 32 + 16, cy = y * 32 + 16, d = forro[1].createRadialGradient(cx, cy, 1, cx, cy, 20); d.addColorStop(0, '#fffbe6'); d.addColorStop(.25, '#ffdf96'); d.addColorStop(1, 'rgba(255,170,80,0)'); forro[1].fillStyle = d; forro[1].fillRect(x * 32, y * 32, 32, 32); }
  add(new THREE.PlaneGeometry(6.4, 2.5).rotateX(Math.PI / 2), basico('#ffffff', {map: textura(forro[0])}), 0, 3.24, 1.35);
  luzEm(10.5, 5.2, soma('#ffb067', luzRedonda, .42), 0, 4.2, 2.9); // o ar em volta do letreiro

  // letreiros verticais, com letras de néon
  const [cv, gv] = tela(256, 920); gv.fillStyle = '#b81d0b'; gv.fillRect(0, 0, 256, 920);
  { const d = gv.createLinearGradient(0, 0, 256, 0); d.addColorStop(0, 'rgba(60,0,0,.4)'); d.addColorStop(.5, 'rgba(255,120,80,.18)'); d.addColorStop(1, 'rgba(60,0,0,.4)'); gv.fillStyle = d; gv.fillRect(0, 0, 256, 920); }
  gv.shadowColor = '#ffb35c'; gv.shadowBlur = 38;
  for (let k = 0; k < 2; k++) [...'CINE'].forEach((l, i) => escrever(gv, l, 128, 205 + i * 215, 220, 230, '#fff4d6'));
  const neon = basico('#ffffff', {map: textura(cv)}), noAr = soma('#ff7a4a', luzRedonda, .4);
  caixa(.5, 5.4, 1.5, vermelho, 7.4, 8.6, .95); caixa(.56, .1, 1.56, latao, 7.4, 11.32, .95); caixa(.56, .1, 1.56, latao, 7.4, 5.88, .95);
  for (const s of [-1, 1]) { const o = add(new THREE.PlaneGeometry(1.4, 5.2), neon, 7.4 + s * .26, 8.6, .95); o.rotation.y = s * Math.PI / 2; }
  caixa(1.5, 5.4, .4, vermelho, -7.4, 8.6, .3); caixa(1.56, .1, .46, latao, -7.4, 11.32, .3); caixa(1.56, .1, .46, latao, -7.4, 5.88, .3);
  add(new THREE.PlaneGeometry(1.4, 5.2), neon, -7.4, 8.6, .51); luzEm(4.4, 8.6, noAr, -7.4, 8.6, .06); luzEm(3.4, 7.8, noAr, 7.4, 8.6, .06);

  // lâmpadas, cada uma com o seu halo
  const lampadas = [];
  for (let i = 0; i <= 26; i++) for (const y of [3.4, 4.95]) lampadas.push([-3.05 + i * 6.1 / 26, y, 2.84]);
  for (const s of [-1, 1]) for (let i = 1; i < 11; i++) for (const y of [3.4, 4.95]) lampadas.push([s * (3.16 + i * .072), y, 2.76 - i * .245]);
  for (let i = 0; i <= 20; i++) for (const x of [-8.12, -6.68]) lampadas.push([x, 5.95 + i * .265, .52]);
  for (let i = 0; i < 16; i++) lampadas.push([Math.sin(i * Math.PI / 8) * .9, 2.2, .85 + Math.cos(i * Math.PI / 8) * .9]);
  const luzes = new THREE.InstancedMesh(new THREE.SphereGeometry(.055, 8, 6), basico('#ffffff'), lampadas.length), halos = new THREE.InstancedMesh(new THREE.PlaneGeometry(.44, .44), soma('#ffffff', luzRedonda, .8), lampadas.length), m4 = new THREE.Matrix4();
  lampadas.forEach(([x, y, z], i) => { luzes.setMatrixAt(i, m4.makeTranslation(x, y, z)); halos.setMatrixAt(i, m4.makeTranslation(x, y, z + .06)); });
  const acesa = new THREE.Color('#fff0b8'), apagada = new THREE.Color('#c9721c'), claraoA = new THREE.Color('#ff9f3d'), claraoB = new THREE.Color('#3d1804');
  const piscar = t => { lampadas.forEach((_, i) => { const v = (i + (t * 7 | 0)) % 3; luzes.setColorAt(i, v ? acesa : apagada); halos.setColorAt(i, v ? claraoA : claraoB); }); luzes.instanceColor.needsUpdate = halos.instanceColor.needsUpdate = true; };
  piscar(0); cena.add(luzes, halos);

  // cartazes nas vitrines, com moldura de latão, vidro e luz em cima
  const vitrines = [], ordem = [4.55, -4.55, 6.75, -6.75, 8.85, -8.85];
  const [cr, gr] = tela(128, 192); { const d = gr.createLinearGradient(0, 0, 128, 150); d.addColorStop(0, 'rgba(255,255,255,.2)'); d.addColorStop(.36, 'rgba(255,255,255,.04)'); d.addColorStop(.37, 'rgba(255,255,255,.13)'); d.addColorStop(.52, 'rgba(255,255,255,0)'); gr.fillStyle = d; gr.fillRect(0, 0, 128, 192); }
  const vidro = basico('#ffffff', {map: textura(cr), transparent: true, depthWrite: false}), deCima = soma('#ffc88a', leque, .5), derrama = soma('#ff9d5a', luzRedonda, .3);
  await Promise.all(filmes.slice(0, 6).map(async (f, i) => {
    const t = textura(await cartaz(f)), x = ordem[i];
    luzEm(3, 3.8, derrama, x, 2.6, .02);
    for (const k of [-1, 1]) { caixa(.11, 2.5, .2, latao, x + k * .81, 2.62, .1); caixa(1.73, .11, .2, latao, x, 2.62 + k * 1.2, .1); }
    caixa(1.9, .12, .34, vermelho, x, 3.97, .16); caixa(1.5, .03, .06, basico('#fff0c4'), x, 3.9, .26);
    const o = add(new THREE.PlaneGeometry(1.52, 2.29), basico('#ffffff', {map: t}), x, 2.62, .06); o.userData.id = f.id; vitrines.push(o);
    luzEm(1.5, 1.3, deCima, x, 3.1, .08).rotation.z = Math.PI; add(new THREE.PlaneGeometry(1.52, 2.29), vidro, x, 2.62, .15);
  }));
  painel.userData.letreiro = true;

  // rua ainda molhada: a calçada devolve a luz da entrada
  const [pedras, juntas] = calcada(); pedras.repeat.set(11, 1.6); juntas.repeat.set(11, 1.6);
  const passeio = add(new THREE.PlaneGeometry(44, 6.4).rotateX(-Math.PI / 2), material('#ffffff', .38, {map: pedras, relevo: juntas, forca: 1.6}), 0, 0, 3.2); passeio.castShadow = false;
  const poca = soma('#ffa050', luzRedonda, .55), rubra = soma('#ff5a36', luzRedonda, .2);
  luzEm(9.5, 8.5, poca, 0, .012, 1.8, true); luzEm(5.4, 11, soma('#ffc283', luzRedonda, .4), 0, .014, 2.6, true);
  for (const s of [-1, 1]) for (let i = 0; i < 3; i++) luzEm(1.7, 5.4, i ? rubra : poca, s * (4.55 + i * 2.15), .013, 1.6, true);
  caixa(44, .2, .25, material('#b9ada3', .8, {relevo: reboco}), 0, -.1, 6.5);
  add(new THREE.PlaneGeometry(60, 16).rotateX(-Math.PI / 2), material('#2b2634', .3, {relevo: T.trama(60, 16), forca: .8}), 0, -.2, 14.5); luzEm(16, 11, poca, 0, -.19, 11, true);
  for (let i = -5; i < 6; i++) add(new THREE.PlaneGeometry(1.9, .16).rotateX(-Math.PI / 2), basico('#d9bf86'), i * 3.6, -.18, 10);

  // ipês amarelos: galhos de verdade e cachos de flores recortados
  const casca = material('#4a3029', .95, {relevo: T.trama(3, 14), forca: 3}), florido = new THREE.MeshBasicMaterial({map: cacho(), alphaTest: .45, side: THREE.DoubleSide}), flores = [], obj = new THREE.Object3D();
  for (const [x, z, k] of [[-10.6, 4, 1.05], [10.8, 4.2, 1.15]]) {
    const ramo = (a, b, r1) => new THREE.TubeGeometry(new THREE.CatmullRomCurve3([a, a.clone().lerp(b, .5).add(new THREE.Vector3((T.acaso(b.x * 9 | 0, 1) - .5) * .4, .12, (T.acaso(b.z * 9 | 0, 2) - .5) * .4)), b]), 6, r1, 6);
    const pe = new THREE.Vector3(0, 0, 0), forca = new THREE.Vector3(x > 0 ? -.15 : .12, 3, 0), partes = [new THREE.CylinderGeometry(.13, .24, 3.05, 9).translate(0, 1.5, 0)], centro = new THREE.Vector3(0, 5.1 * k, 0);
    for (let i = 0; i < 9; i++) { const a = i * 2.4, d = 1 + i % 3 * .45; partes.push(ramo(forca, new THREE.Vector3(Math.cos(a) * d, 4 + i % 4 * .55, Math.sin(a) * d).multiplyScalar(k), .055)); }
    add(mergeGeometries(partes), casca, x, pe.y, z);
    for (let i = 0; i < 230; i++) {
      // espalhadas por uma copa achatada, mais cheia por fora; embaixo e por dentro a luz chega menos
      const a = i * 2.39996, h = 1 - 2 * (i + .5) / 230, raio = .55 + Math.sqrt(T.acaso(i, 21)) * .5, l = Math.sqrt(1 - h * h) * raio, onda = 1 + .22 * Math.sin(a * 3 + h * 4);
      const q = new THREE.Vector3(Math.cos(a) * l * 2.25 * onda, h * raio * 1.5, Math.sin(a) * l * 1.9 * onda).multiplyScalar(k);
      flores.push([x + q.x, centro.y + q.y, z + q.z, a, h, (.75 + T.acaso(i, 22) * .55) * k, Math.max(.3, .62 + .55 * (raio - .8) + .34 * h - .16 * Math.cos(a) * Math.sqrt(1 - h * h)) * (.85 + T.acaso(i, 23) * .3)]);
    }
    caixa(1.3, .12, 1.3, material('#4d3529', 1), x, .03, z);
  }
  const copa = new THREE.InstancedMesh(new THREE.PlaneGeometry(1, 1), florido, flores.length), tom = new THREE.Color();
  // a luz de cada cacho já vem calculada pelo lugar dele na copa: assim ela se lê como um volume, e não como folhas soltas
  flores.forEach(([x, y, z, a, h, t, luz], i) => { obj.position.set(x, y, z); obj.rotation.set(-h * .9 + (T.acaso(i, 31) - .5), (T.acaso(i, 32) - .5) * 2.2, a); obj.scale.setScalar(t); obj.updateMatrix(); copa.setMatrixAt(i, obj.matrix); copa.setColorAt(i, tom.setRGB(luz * 1.25, luz * 1.12, luz * .8 + .06)); });
  copa.castShadow = true; cena.add(copa); obj.scale.setScalar(1);
  const N = 90, petalas = new THREE.InstancedMesh(new THREE.CircleGeometry(.06, 5).scale(1, .7, 1), material('#ffc73a', .8, {side: THREE.DoubleSide}), N);
  const caindo = Array.from({length: N}, (_, i) => ({x: (i % 2 ? 1 : -1) * (6.5 + (i * 37 % 50) / 9), z: 2 + (i * 53 % 40) / 9, f: (i * 29 % 100) / 100, chao: i % 3 !== 1}));
  const vento = t => { caindo.forEach((q, i) => {
    const k = q.chao ? 1 : (q.f + t * .06) % 1;
    obj.position.set(q.x + Math.sin(t * .8 + i) * .5 * (1 - k), .03 + (1 - k) * 5, q.z); obj.rotation.set(k === 1 ? -Math.PI / 2 : t + i, k === 1 ? 0 : i, i); obj.updateMatrix(); petalas.setMatrixAt(i, obj.matrix);
  }); petalas.instanceMatrix.needsUpdate = true; };
  vento(0); cena.add(petalas);

  // a fila: uma figura para cada pessoa com ingresso para as próximas horas, até caber na calçada
  const naFila = Math.min(FILA_MAXIMA, op.chegando ?? 0), fila = [];
  if (naFila) {
    const capsula = (r1, a, x, y, z, sx = 1, sz = 1) => new THREE.CapsuleGeometry(r1, a, 3, 8).scale(sx, 1, sz).translate(x, y, z);
    const partes = [
      [mergeGeometries([capsula(.15, .34, 0, 1.18, 0, 1.25, .8), capsula(.05, .42, -.23, 1.13, .02), capsula(.05, .42, .23, 1.13, .02)]), i => ['#8f2f22', '#1f6f8b', '#c98a1e', '#5a3a5b', '#e9dccb', '#2f6b54', '#31405c'][i * 5 % 7]],
      [mergeGeometries([capsula(.075, .62, -.09, .46, 0), capsula(.075, .62, .09, .46, 0), new THREE.BoxGeometry(.11, .08, .26).translate(-.09, .04, .05), new THREE.BoxGeometry(.11, .08, .26).translate(.09, .04, .05)]), i => ['#232a3d', '#3c2f2a', '#4b5a70', '#1d1b22'][i * 3 % 4]],
      [new THREE.SphereGeometry(.115, 14, 10).scale(.9, 1.16, 1).translate(0, 1.62, .01), i => ['#f0c5a4', '#8a5a3c', '#5b3826', '#d9a078', '#b57a52'][i * 3 % 5]],
      [new THREE.SphereGeometry(.13, 14, 10, 0, 7, 0, 1.75).scale(.95, 1.12, 1.05).rotateX(-.35).translate(0, 1.64, -.01), i => ['#1c110e', '#3a2217', '#121214', '#6b4a2b', '#8d8a88'][i * 7 % 5]]
    ].map(([g, tom]) => { const o = new THREE.InstancedMesh(g, material('#ffffff', .85), naFila), c = new THREE.Color(); for (let i = 0; i < naFila; i++) o.setColorAt(i, c.set(tom(i))); o.castShadow = o.receiveShadow = true; o.frustumCulled = false; cena.add(o); return o; });
    fila.push(...partes);
  }
  // cada um espera do seu jeito: muda o peso de perna, olha em volta
  const esperar = t => { for (let i = 0; i < naFila; i++) {
    const a = T.acaso(i, 61), b = T.acaso(i, 62);
    obj.position.set(.95 + i * .62 + (i % 2 ? -.1 : 0) + Math.sin(t * (.25 + a * .2) + i * 3) * .03, 0, 2.15 + (b - .5) * .5); obj.scale.setScalar(.9 + a * .16);
    obj.rotation.set(0, (i ? -1.35 : 3.1) + (a - .5) * 1.5 + Math.sin(t * .3 + i * 2) * .18, Math.sin(t * (.5 + b * .4) + i) * .018); obj.updateMatrix();
    for (const o of fila) o.setMatrixAt(i, obj.matrix);
  } for (const o of fila) o.instanceMatrix.needsUpdate = true; obj.scale.setScalar(1); };
  esperar(0);

  // luz: o céu por cima, o último sol de lado e a marquise acesa
  cena.add(new THREE.HemisphereLight(...momento.ceu));
  const sol = new THREE.DirectionalLight(...momento.sol); sol.position.set(...momento.lado); sol.castShadow = true;
  Object.assign(sol.shadow.camera, {left: -14, right: 14, top: 14, bottom: -6}); sol.shadow.mapSize.set(2048, 2048); sol.shadow.bias = -.0006; sol.shadow.normalBias = .03; sol.shadow.radius = 5; cena.add(sol);
  const quente = new THREE.PointLight('#ffb45c', 45 * Math.max(.3, momento.acesa), 12, 1.7); quente.position.set(0, 2.95, 2.3); cena.add(quente);
  r.shadowMap.needsUpdate = true;

  // letreiro troca de filme sozinho
  let atual = 0, trocar = 4.5;
  const mostrar = i => { atual = i % Math.max(1, filmes.length); const f = filmes[atual]; frente.escreva((f?.titulo || 'EM BREVE').toUpperCase(), (f?.horario || 'CINEMAAPP').toUpperCase()); p.sujo = true; };
  mostrar(0);

  const base = new THREE.Vector3(0, 2.4, 19), mira = new THREE.Vector3(0, 5, 0), rato = {x: 0, y: 0, vx: 0, vy: 0};
  let entrada = null, pausado = false, passeio3d = 0, alvoPasseio = 0, limite = 0, metros = 0;
  // cabe sempre a marquise com os dois cartazes vizinhos inteiros, e a calçada fica livre para os botões
  p.aoRedimensionar = asp => {
    // o céu cobre a cena sem esticar as nuvens
    const c = cena.background, k = asp / 2; c.repeat.set(Math.min(1, k), Math.min(1, 1 / k)); c.offset.set((1 - c.repeat.x) / 2, 0);
    const T = Math.tan(20 * Math.PI / 180), meia0 = Math.max(17.5 * T * asp, 5.65), pode = filmes.length > 2 && meia0 < 8;
    op.aoDeslizar?.(pode);
    const chao = Math.min(.42, ((op.comandos?.offsetHeight ?? 56) + 30) / alvo.clientHeight);
    base.z = Math.max(17.5, 11.3 / (2 * T * asp), 10.6 / (2 * T * (1 - chao)));
    mira.y = 2 * T * base.z * (.5 - chao) + .1;
    const meia = T * asp * base.z; metros = 2 * meia / alvo.clientWidth;
    limite = pode ? 10.2 - meia : 0; alvoPasseio = Math.max(-limite, Math.min(limite, alvoPasseio));
  };
  p.aoQuadro = (t, dt) => {
    rato.vx += (rato.x - rato.vx) * Math.min(1, dt * 3); rato.vy += (rato.y - rato.vy) * Math.min(1, dt * 3);
    const anda = Math.abs(alvoPasseio - passeio3d) > .004;
    passeio3d += (alvoPasseio - passeio3d) * (parado ? 1 : Math.min(1, dt * 12));
    camera.position.set(base.x + passeio3d + rato.vx * 3.2, base.y - rato.vy * .9, base.z); camera.lookAt(mira.x + passeio3d, mira.y, mira.z);
    if (entrada) {
      entrada.k = Math.min(1, entrada.k + dt / 1.5); const k = suave(entrada.k);
      camera.position.lerp(new THREE.Vector3(1.9, 1.75, .6), k); camera.lookAt(mira.x + 1.9 * k, mira.y + (1.7 - mira.y) * k, -3 * k);
      if (entrada.k === 1) { const f = entrada.fim; entrada = null; f(); }
      return true;
    }
    if (parado || pausado) return anda || Math.abs(rato.x - rato.vx) + Math.abs(rato.y - rato.vy) > .002;
    piscar(t); vento(t); esperar(t);
    if ((trocar -= dt) < 0) { trocar = 4.5; mostrar(atual + 1); }
    return true;
  };

  const el = r.domElement, raio = new THREE.Raycaster(), v2 = new THREE.Vector2();
  const achar = e => { const c = el.getBoundingClientRect(); v2.set((e.clientX - c.left) / c.width * 2 - 1, 1 - (e.clientY - c.top) / c.height * 2); raio.setFromCamera(v2, camera); const o = raio.intersectObjects([...vitrines, painel])[0]?.object; return o && (o === painel ? filmes[atual]?.id : o.userData.id); };
  el.addEventListener('pointermove', e => { if (e.pointerType !== 'mouse') return; const c = el.getBoundingClientRect(); if (!parado) { rato.x = (e.clientX - c.left) / c.width * 2 - 1; rato.y = (e.clientY - c.top) / c.height * 2 - 1; } el.style.cursor = achar(e) ? 'pointer' : ''; });
  el.addEventListener('pointerleave', () => { rato.x = rato.y = 0; });
  let ini = null;
  el.addEventListener('pointerdown', e => { if (e.isPrimary) ini = [e.clientX, e.clientY, alvoPasseio, rato.x]; });
  el.addEventListener('pointermove', e => { if (!ini) return;
    if (limite) { alvoPasseio = Math.max(-limite, Math.min(limite, ini[2] - (e.clientX - ini[0]) * metros)); p.sujo = true; }
    else if (e.pointerType !== 'mouse' && !parado) rato.x = Math.max(-1.4, Math.min(1.4, ini[3] - (e.clientX - ini[0]) / 130));
  });
  el.addEventListener('pointercancel', () => { ini = null; });
  addEventListener('pointerup', e => { const a = ini; ini = null; if (a && e.target === el && Math.hypot(e.clientX - a[0], e.clientY - a[1]) < 7) { const id = achar(e); if (id !== undefined) op.aoAbrir?.(id); } });

  p.iniciar();
  if (op.comandos) { const ro = new ResizeObserver(() => p.fim ? ro.disconnect() : p.medir()); ro.observe(op.comandos); }
  return {mostrar, pausar(v) { pausado = v; }, entrar(fim) { if (parado || p.perdido) return fim(); entrada = {k: 0, fim}; }, destruir: p.destruir};
}
