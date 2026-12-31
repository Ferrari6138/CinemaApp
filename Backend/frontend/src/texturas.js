import {THREE, tela, textura} from './base.js';

// Tudo é desenhado aqui, na hora: nenhuma foto para baixar, e nada de outro site.
/** Número de 0 a 1 que parece sorteado, mas é sempre o mesmo para o mesmo ponto. */
export const acaso = (x, y) => { let n = Math.imul(x, 374761393) + Math.imul(y, 668265263) | 0; n = Math.imul(n ^ n >>> 13, 1274126177); return ((n ^ n >>> 16) >>> 0) / 4294967296; };
const LADO = 256;
let nuvem = null;

/** Ruído suave de 0 a 1 que se repete sem emenda; u e v em voltas da textura. */
export function ruido(u, v) {
  if (!nuvem) {
    nuvem = new Float32Array(LADO * LADO);
    for (let o = 0, n = 4, peso = .5; o < 5; o++, n *= 2, peso /= 2) for (let y = 0; y < LADO; y++) for (let x = 0; x < LADO; x++) {
      const fx = x / LADO * n, fy = y / LADO * n, i = fx | 0, j = fy | 0, a = fx - i, b = fy - j, s = a * a * (3 - 2 * a), t = b * b * (3 - 2 * b);
      const h = (p, q) => acaso(p % n + o * 57, q % n);
      nuvem[y * LADO + x] += peso * ((h(i, j) * (1 - s) + h(i + 1, j) * s) * (1 - t) + (h(i, j + 1) * (1 - s) + h(i + 1, j + 1) * s) * t);
    }
  }
  const dobra = k => Math.floor((k - Math.floor(k)) * LADO) % LADO;
  return nuvem[dobra(v) * LADO + dobra(u)];
}

/** Canvas pintado ponto a ponto; f(u, v) devolve um cinza ou [r, g, b, a], de 0 a 1. */
export function pontos(l, a, f) {
  const [c, g] = tela(l, a), d = g.createImageData(l, a);
  for (let y = 0, i = 0; y < a; y++) for (let x = 0; x < l; x++, i += 4) {
    const p = f(x / l, y / a), v = typeof p === 'number' ? [p, p, p] : p;
    d.data[i] = v[0] * 255; d.data[i + 1] = v[1] * 255; d.data[i + 2] = v[2] * 255; d.data[i + 3] = (v[3] ?? 1) * 255;
  }
  g.putImageData(d, 0, 0);
  return c;
}

/** Textura de relevo (sem cor) que se repete. */
export function relevo(c, rx = 1, ry = 1) {
  const t = new THREE.CanvasTexture(c); t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(rx, ry); t.anisotropy = 8;
  return t;
}
const repetir = (c, rx, ry) => { const t = textura(c); t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(rx, ry); return t; };

/** Estofado: gomos costurados na metade esquerda, couro liso na direita. */
export const estofado = () => relevo(pontos(512, 256, (u, v) => {
  const fio = acaso(u * 512 | 0, v * 256 | 0) * .1;
  if (u >= .5) return .55 + ruido(u * 3, v * 3) * .25 + fio * .4;
  const gomo = Math.abs(Math.sin(u * 2 * 5 * Math.PI)), costura = Math.min(1, Math.abs(v - .14) * 60);
  return (.25 + .6 * gomo ** .45) * (.55 + .45 * costura) + fio;
}));

/** Trama fina de tecido. */
export const trama = (rx, ry) => relevo(pontos(128, 128, (u, v) => .45 + .2 * Math.sin(u * 128 * Math.PI / 2) * Math.sin(v * 128 * Math.PI / 2) + acaso(u * 128 | 0, v * 128 | 0) * .3), rx, ry);

/** Carpete com leques, no verde e no dourado da casa. */
export const carpete = (fundo, traco, rx, ry) => repetir(pontos(256, 256, (u, v) => {
  const n = 2, fila = Math.floor(v * n * 2), x = (u * n + (fila % 2) / 2) % 1 - .5, y = 1 - (v * n * 2) % 1;
  let d = Math.hypot(x, y * .5); if (d > .5) d = Math.hypot(Math.abs(x) - .5, y * .5 + .5);
  const arco = Math.abs((d * 9) % 1 - .5) < .1 ? .75 : 0, fio = .72 + acaso(u * 256 | 0, v * 256 | 0) * .4;
  return fundo.map((c, i) => Math.min(1, (c + (traco[i] - c) * arco) * fio));
}), rx, ry);

/** Tábuas de madeira envernizada, com veios. */
export const madeira = (rx, ry) => repetir(pontos(512, 256, (u, v) => {
  const t = Math.floor(v * 8), meio = Math.min(1, Math.abs((v * 8) % 1 - 0) * 22, Math.abs(1 - (v * 8) % 1) * 22), topo = Math.min(1, Math.abs(((u + acaso(t, 3)) % 1) - .5) * 260);
  const veio = ruido(u * .7 + t * .37, v * 9 + ruido(u * 2, v) * .35), k = (.5 + .5 * veio + acaso(t, 9) * .22) * (.35 + .65 * meio * topo);
  return [.5 * k, .25 * k, .15 * k];
}), rx, ry);

/** Desgaste suave: tira o ar de plástico de uma parede lisa. */
export const parede = (rx, ry) => repetir(pontos(256, 256, (u, v) => { const k = .84 + ruido(u, v) * .2 + (acaso(u * 256 | 0, v * 256 | 0) - .5) * .05; return [k, k, k].map(c => Math.min(1, c)); }), rx, ry);

/** Mancha redonda de luz, para somar à superfície. */
export const brilho = () => textura(pontos(128, 128, (u, v) => { const d = Math.max(0, 1 - Math.hypot(u - .5, v - .5) * 2), k = d * d * (3 - 2 * d) * .55 + d ** 6 * .45; return [1, 1, 1, k]; }));

/** Facho de uma arandela na parede: nasce na lâmpada, embaixo, e se abre para cima. */
export const facho = () => textura(pontos(128, 256, (u, v) => {
  const y = 1 - v, x = Math.abs(u - .5) * 2, borda = .1 + Math.sqrt(y) * .85, dentro = Math.max(0, 1 - x / borda), suave = Math.min(1, dentro * 2.2);
  return [1, 1, 1, suave * suave * (3 - 2 * suave) * Math.min(1, .028 / (.02 + y * y * .5)) * (1 - y) ** .8];
}));
