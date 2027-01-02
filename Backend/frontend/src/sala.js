import {THREE, COR, palco, cartaz, tela, textura, escrever, semMovimento, suave, aparelhoFraco, carregarFonte} from './base.js';
import * as T from './texturas.js';
import {projecao} from './projecao.js';
import {som} from './som.js';
import {RoundedBoxGeometry} from 'three/examples/jsm/geometries/RoundedBoxGeometry.js';
import {mergeGeometries} from 'three/examples/jsm/utils/BufferGeometryUtils.js';

// Medidas em metros. A primeira fila fica a 6 m da tela e cada fila sobe 34 cm.
const TELA = {l: 8.6, a: 3.65, y: 3.35}, FILA = 1.2, PRIMEIRA = 6, DEGRAU = .34, POLTRONA = .62, CORREDOR = 1.1, OLHOS = 1.2, MEIA = 5.6, FUNDO = PRIMEIRA + 9 * FILA + 2.2;
export const MEDIDAS = {TELA, FILA, PRIMEIRA, DEGRAU, MEIA, FUNDO};

export function posicao(assento) {
  const fila = assento.charCodeAt(0) - 65, col = +assento.slice(1);
  return {x: (col - 5.5) * POLTRONA + Math.sign(col - 5.5) * CORREDOR / 2, y: fila * DEGRAU, z: PRIMEIRA + fila * FILA};
}

/** Distância até a tela e quanto do campo de visão ela ocupa, na horizontal. */
export function medidas(assento) {
  const {x, z} = posicao(assento);
  const angulo = (Math.atan((TELA.l / 2 - x) / z) + Math.atan((TELA.l / 2 + x) / z)) * 180 / Math.PI;
  return {distancia: Math.hypot(x, z), angulo, lado: Math.atan(Math.abs(x) / z) * 180 / Math.PI};
}

/** Nota de 0 a 1: melhor no centro e a cerca de 40° de tela, sem ficar colado nela. */
export function nota(assento) {
  const m = medidas(assento);
  return Math.max(0, 1 - Math.abs(m.angulo - 40) / 45 - m.lado / 60);
}

/** Quatro degraus da nota, de 1 (fraca) a 4 (ótima), para o mapa de calor. */
export function nivel(assento) {
  const n = nota(assento);
  return n >= .8 ? 4 : n >= .68 ? 3 : n >= .5 ? 2 : 1;
}

/** Da vista mais fraca à melhor. As mesmas cores estão em cinema.css, no mapa em HTML. */
export const CALOR = [null, '#ffe3dc', '#f7a08f', '#e2543c', '#b3200b'];

/** Símbolos dos lugares acessíveis em uma grade de 24 por 24, iguais aos de partes.html. */
export const SIMBOLOS = {
  cadeirante: 'M12 2a2 2 0 1 1 0 4 2 2 0 0 1 0-4zM19 13v-2c-1.5 0-3.1-.8-4.1-1.8l-1.3-1.5c-.4-.4-.9-.7-1.5-.7-1.2 0-2.1 1-2.1 2.1V15c0 1.1.9 2 2 2h5v5h2v-5.5c0-1.1-.9-2-2-2h-3v-3.4c1.3 1 3.2 1.9 5 1.9zM12.8 18a3 3 0 1 1-3.8-3.8v-2.1a5 5 0 1 0 5.9 5.9z',
  acompanhante: 'M8 4a3.2 3.2 0 1 1 0 6.4A3.2 3.2 0 0 1 8 4zM1.5 20c0-4.5 2.5-8 6.5-8s6.5 3.5 6.5 8zM17 6.5a2.6 2.6 0 1 1 0 5.2 2.6 2.6 0 0 1 0-5.2zM16.3 20h6.2c0-4-1.9-7-5.3-7-.9 0-1.7.2-2.4.6.9 1.7 1.5 3.9 1.5 6.4z'
};

/** Um símbolo desenhado com o canto em (x, y). */
export function simbolo(g, tipo, x, y, lado, cor) {
  g.save(); g.translate(x, y); g.scale(lado / 24, lado / 24); g.fillStyle = cor; g.fill(new Path2D(SIMBOLOS[tipo])); g.restore();
}

/** Trechos seguidos de lugares acessíveis em cada fila: cada um ganha uma placa com símbolo e nome. */
export function trechos(especiais) {
  const grupos = [];
  for (const [id, tipo] of [...especiais].sort(([a], [b]) => a[0].localeCompare(b[0]) || a.slice(1) - b.slice(1))) {
    const g = grupos.at(-1);
    if (g && g.fila === id[0] && +id.slice(1) === g.fim + 1) { g.fim++; g.tipos.add(tipo); g.ids.push(id); }
    else grupos.push({fila: id[0], fim: +id.slice(1), tipos: new Set([tipo]), ids: [id]});
  }
  return grupos.map(g => { const p = g.ids.map(posicao); return {tipos: ['cadeirante', 'acompanhante'].filter(t => g.tipos.has(t)), x: p.reduce((s, q) => s + q.x, 0) / p.length, y: p[0].y, z: p[0].z}; });
}

/** Placa com símbolo e nome, uma linha por tipo de lugar. */
export function placa(tipos) {
  const [c, g] = tela(512, 104 * tipos.length + 16);
  g.fillStyle = '#fffdf6'; g.beginPath(); g.roundRect(0, 0, c.width, c.height, 22); g.fill();
  tipos.forEach((t, i) => { simbolo(g, t, 18, 16 + i * 104, 88, COR.tinta); escrever(g, t[0].toUpperCase() + t.slice(1), 122, 84 + i * 104, 374, 74, COR.tinta, 'left'); });
  return c;
}

/** As n poltronas vizinhas livres com a melhor vista, sem separar o grupo pelo corredor. */
/** n poltronas livres lado a lado, com a melhor vista. Com amigos na sala, ficar perto deles pesa mais que a vista. */
export function melhores(todos, ocupados, n, amigos = []) {
  let melhor = null, pontos = -Infinity;
  const longe = (a, b) => Math.abs(a.charCodeAt(0) - b.charCodeAt(0)) * 1.5 + Math.abs(a.slice(1) - b.slice(1));
  for (const a of todos) {
    const fila = a[0], c = +a.slice(1), grupo = Array.from({length: n}, (_, i) => fila + (c + i));
    if (grupo.some(g => !todos.includes(g) || ocupados.has(g))) continue;
    let p = grupo.reduce((s, g) => s + nota(g), 0) / n;
    if (n <= 5 && c <= 5 && c + n - 1 > 5) p -= .25;
    if (amigos.length) p -= Math.min(...grupo.flatMap(g => amigos.map(f => longe(g, f)))) * .3;
    if (p > pontos) { pontos = p; melhor = grupo; }
  }
  return melhor;
}

const CENTRO = new THREE.Vector3(0, 1.6, 9.2), CIMA = new THREE.Vector3(0, 1, 0);

/** Onde fica a câmera: atrás e acima da sala, ou nos olhos de quem senta na poltrona. */
export function enquadrar(vista, aspecto, {giro = 0, inclina = .7, olharX = 0, olharY = 0} = {}) {
  const pos = new THREE.Vector3(), mira = new THREE.Vector3();
  if (!vista) {
    const d = 14.6 * Math.max(1, 1.12 / aspecto);
    pos.set(Math.sin(giro) * Math.cos(inclina) * d, Math.sin(inclina) * d, Math.cos(giro) * Math.cos(inclina) * d).add(CENTRO);
    return {pos, mira: mira.copy(CENTRO), fov: 45};
  }
  const q = posicao(vista);
  pos.set(q.x, q.y + OLHOS, q.z + .02); mira.set(0, TELA.y, 0).sub(pos).applyAxisAngle(CIMA, olharX);
  mira.y += olharY * mira.length(); mira.add(pos);
  // o campo de visão é o de quem está sentado; em telas estreitas, abre até caber a tela do cinema
  const v = 2 * Math.atan(Math.tan(37 * Math.PI / 180) / aspecto) * 180 / Math.PI;
  return {pos, mira, fov: Math.min(86, Math.max(50, v))};
}

/** Almofada: uma caixa com quinas arredondadas e face estufada. zona 0 usa os gomos do estofado; 1, o couro liso. */
function almofada(l, a, p, {nx = 4, ny = 4, bojo = .04, zona = 0, tom = 1} = {}) {
  const g = new THREE.BoxGeometry(l, a, p, nx, ny, 1), q = g.attributes.position, uv = g.attributes.uv, pontas = k => 4 * Math.max(0, Math.abs(k) - .5) ** 2;
  for (let i = 0; i < q.count; i++) {
    const x = q.getX(i), y = q.getY(i), z = q.getZ(i), u = 2 * x / l, v = 2 * y / a;
    q.setXYZ(i, x * (1 - .13 * pontas(v)), y * (1 - .1 * pontas(u)), z * (1 - .45 * Math.max(Math.abs(u), Math.abs(v)) ** 6) + Math.sign(z) * bojo * (1 - u * u) * (1 - v * v));
    uv.setX(i, (uv.getX(i) * .98 + .01 + zona) / 2);
  }
  g.setAttribute('color', new THREE.Float32BufferAttribute(new Float32Array(q.count * 3).fill(tom), 3));
  return g;
}

/** Normais contínuas entre faces vizinhas, para a luz correr macia pela almofada. */
function amaciar(g) {
  g.computeVertexNormals();
  const q = g.attributes.position, n = g.attributes.normal, somas = new Map(), chave = i => [q.getX(i), q.getY(i), q.getZ(i)].map(k => Math.round(k * 1e4)).join();
  for (let i = 0; i < q.count; i++) { const v = somas.get(chave(i)) ?? new THREE.Vector3(); v.add(new THREE.Vector3().fromBufferAttribute(n, i)); somas.set(chave(i), v); }
  for (let i = 0; i < q.count; i++) { const v = somas.get(chave(i)).clone().normalize(); n.setXYZ(i, v.x, v.y, v.z); }
  return g;
}

// São até 100 poltronas por quadro: cada uma usa 484 triângulos
function geometriaPoltrona() {
  const lados = [-.3, .3], braco = tom => ({nx: 1, ny: 1, bojo: 0, zona: 1, tom});
  const g = mergeGeometries([
    amaciar(almofada(.5, .7, .15, {nx: 6, ny: 5, bojo: .045})).rotateX(.16).translate(0, .84, .26),
    amaciar(almofada(.54, .76, .06, {nx: 6, ny: 5, bojo: .035, zona: 1, tom: .5})).rotateX(.16).translate(0, .81, .35),
    amaciar(almofada(.5, .5, .17, {bojo: .04})).rotateX(-Math.PI / 2).translate(0, .44, .02),
    ...lados.map(x => amaciar(almofada(.075, .06, .48, braco(.16))).translate(x, .67, .03)),
    ...lados.map(x => almofada(.04, .5, .34, braco(.22)).translate(x, .4, .08)),
    almofada(.34, .36, .24, braco(.12)).translate(0, .18, .08)
  ]);
  // a sombra que uma parte faz na outra já vem pintada: embaixo e entre as poltronas chega pouca luz
  const q = g.attributes.position, c = g.attributes.color;
  for (let i = 0; i < q.count; i++) { const k = c.getX(i) * Math.min(1, .3 + Math.max(0, q.getY(i) - .1) * .85); c.setXYZ(i, k, k, k); }
  return g;
}

function geometriaCadeira() {
  const parte = g => { const n = g.index ? g.toNonIndexed() : g; return n; };
  return mergeGeometries([
    ...[-.27, .27].map(x => parte(new THREE.TorusGeometry(.29, .025, 4, 16).rotateY(Math.PI / 2).translate(x, .3, .1))),
    parte(new THREE.BoxGeometry(.44, .07, .44).translate(0, .46, 0)),
    parte(new THREE.BoxGeometry(.44, .46, .05).translate(0, .72, .24)),
    parte(new THREE.BoxGeometry(.4, .04, .14).translate(0, .12, -.36)),
    ...[-.2, .2].map(x => parte(new THREE.BoxGeometry(.03, .34, .03).translate(x, .28, -.28)))
  ]);
}

/** O que os materiais refletem: uma caixa escura com a tela na frente e luz quente nas laterais. */
function reflexos(r, luzTela) {
  const mini = new THREE.Scene(), por = (l, a, p, cor, x, y, z, k) => { const m = new THREE.Mesh(new THREE.BoxGeometry(l, a, p), new THREE.MeshBasicMaterial({color: new THREE.Color(cor).multiplyScalar(k)})); m.position.set(x, y, z); mini.add(m); };
  mini.background = new THREE.Color('#16302b');
  por(9, 4, .2, luzTela, 0, 1.5, -9, 5);
  for (const s of [-1, 1]) for (const y of [-2, 1.5, 5]) por(.3, .5, 16, '#ffc27a', s * 7, y, 0, 6);
  por(10, .2, 16, '#ffe9c4', 0, 8, 0, 1.6);
  const pm = new THREE.PMREMGenerator(r), alvo = pm.fromScene(mini, .03);
  pm.dispose(); mini.traverse(o => { o.geometry?.dispose(); o.material?.dispose(); });
  return alvo;
}

/** Pano pregueado. A origem fica na borda de fora, e abrir a cortina é estreitar o pano: as pregas se juntam. */
function cortina(l, a, material, dobras = 14) {
  const g = new THREE.PlaneGeometry(l, a, dobras * 7, 1).translate(l / 2, 0, 0), p = g.attributes.position;
  for (let i = 0; i < p.count; i++) { const k = p.getX(i) / l * dobras * Math.PI * 2; p.setZ(i, Math.sin(k + Math.sin(k * .37) * 1.1) * .13 + Math.sin(k * .23) * .05); }
  g.computeVertexNormals();
  return new THREE.Mesh(g, material);
}

export async function imagemDaTela(filme) {
  const [c, g] = tela(1024, 435);
  const arte = await cartaz(filme);
  g.filter = 'blur(22px) saturate(1.3)'; g.drawImage(arte, -40, -500, 1104, 1500); g.filter = 'none';
  g.fillStyle = 'rgba(20,8,30,.35)'; g.fillRect(0, 0, 1024, 435);
  g.drawImage(arte, 90, 42, 234, 351);
  const palavras = filme.titulo.toUpperCase().split(' '), linhas = [''];
  for (const p of palavras) {
    if ((linhas.at(-1) + ' ' + p).trim().length > 13 && linhas.at(-1)) linhas.push(p); else linhas.push((linhas.pop() + ' ' + p).trim());
  }
  const n = Math.min(3, linhas.length);
  linhas.slice(0, 3).forEach((t, i) => escrever(g, t, 370, 240 + (i - (n - 1) / 2) * 104, 590, 112, '#fff', 'left'));
  const {data} = g.getImageData(0, 0, 1024, 435), soma = [0, 0, 0];
  for (let i = 0; i < data.length; i += 4 * 97) for (let k = 0; k < 3; k++) soma[k] += data[i + k];
  const maior = Math.max(...soma) || 1;
  return [c, new THREE.Color(...soma.map(v => (v / maior) ** 2))];
}

/**
 * Sala de cinema em escala.
 * op: {filme, assentos: [ids], ocupados: Set, escolhidos: Set, especiais: Map(id, tipo), calor, aoTocar(id), aoMudarVista(id|null)}
 * calor é lido a cada atualizar(): ligado, pinta as poltronas livres pela qualidade da vista
 */
export async function sala(alvo, op) {
  await carregarFonte();
  const [[img, luzTela], arte] = await Promise.all([imagemDaTela(op.filme), cartaz(op.filme, 600, 900)]);
  const p = palco(alvo, 45, {...op, nome: 'sala', exposicao: 1.15}), {cena, camera, r} = p, parado = semMovimento();
  cena.background = new THREE.Color('#020a08');
  r.shadowMap.enabled = true; r.shadowMap.type = THREE.PCFSoftShadowMap; r.shadowMap.autoUpdate = false;

  // materiais físicos, cada um com o seu par simples para aparelhos que não dão conta
  const pares = new Map(), pelo = {value: 0};
  let fisicos = !aparelhoFraco(r);
  const material = (cor, aspero, {metal = 0, map = null, relevo = null, forca = 1, veludo = false, tons = false} = {}) => {
    const rico = new THREE.MeshStandardMaterial({color: cor, roughness: aspero, metalness: metal, map, bumpMap: relevo, bumpScale: forca, vertexColors: tons});
    // o veludo clareia nas bordas, onde se vê o pelo de lado
    if (veludo) { rico.onBeforeCompile = s => { s.uniforms.pelo = pelo; s.fragmentShader = 'uniform float pelo;\n' + s.fragmentShader.replace('#include <emissivemap_fragment>', `#include <emissivemap_fragment>
      totalEmissiveRadiance += diffuseColor.rgb * pelo * pow(1. - saturate(dot(normal, normalize(vViewPosition))), 2.6);`); }; rico.customProgramCacheKey = () => 'veludo'; }
    const leve = new THREE.MeshLambertMaterial({color: cor, map, vertexColors: tons});
    leve.color = rico.color; // muda junto
    pares.set(rico, leve); pares.set(leve, rico);
    return fisicos ? rico : leve;
  };
  const trocarMateriais = () => { cena.traverse(o => { if (pares.has(o.material)) o.material = pares.get(o.material); }); fisicos = !fisicos; sol.castShadow = fisicos; r.shadowMap.needsUpdate = true; r.domElement.dataset.materiais = fisicos ? 'fisicos' : 'simples'; luzes(); p.sujo = true; };
  p.simplificar = () => { if (!fisicos) return null; trocarMateriais(); return trocarMateriais; };
  const add = (g, m, x = 0, y = 0, z = 0) => { const o = new THREE.Mesh(g, m); o.position.set(x, y, z); o.receiveShadow = !!m.isMeshStandardMaterial || !!m.isMeshLambertMaterial; cena.add(o); return o; };
  const soma = (cor, map) => new THREE.MeshBasicMaterial({color: cor, map, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, toneMapped: false});
  const fundoZ = FUNDO, meia = MEIA, luzRedonda = T.brilho(), pano = T.trama(24, 24);
  const veludo = material('#b01c10', .85, {relevo: T.trama(9, 9), forca: .25, veludo: true});

  // tela, moldura e parede da frente
  const filme = projecao(img, arte); filme.luzDoQuadro(luzTela);
  add(new THREE.PlaneGeometry(meia * 2, 8), material('#06211c', .95, {relevo: pano}), 0, 4, -.3);
  add(new THREE.BoxGeometry(TELA.l + .3, TELA.a + .3, .1), material('#050505', .5, {metal: .3}), 0, TELA.y, -.08);
  add(new THREE.PlaneGeometry(TELA.l, TELA.a), filme.material, 0, TELA.y, 0);
  // claridade que a tela espalha no ar, na parede, no palco e no teto
  const halo = add(new THREE.PlaneGeometry(TELA.l * 2.1, TELA.a * 2.9), soma(luzTela, luzRedonda), 0, TELA.y, -.2);
  const noPalco = add(new THREE.PlaneGeometry(11, 3.4).rotateX(-Math.PI / 2), soma(luzTela, luzRedonda), 0, .712, .1);
  const noTeto = add(new THREE.PlaneGeometry(12, 13).rotateX(Math.PI / 2), soma(luzTela, luzRedonda), 0, 7.93, 2.2);
  const noPiso = add(new THREE.PlaneGeometry(11.2, 6).rotateX(-Math.PI / 2), soma(luzTela, luzRedonda), 0, .012, 2.4);

  // palco e cortina
  add(new THREE.BoxGeometry(10.2, .7, 1.5), material('#ffffff', .46, {map: T.madeira(1.4, 1)}), 0, .35, .7);
  add(new THREE.BoxGeometry(10.24, .05, .06), material('#c9912e', .3, {metal: .8}), 0, .69, 1.46);
  const cortinas = [-1, 1].map(s => { const c = cortina(5.7, 5.6, veludo, 11); c.position.set(s * 5.6, 3.45, .3); c.rotation.y = s > 0 ? Math.PI : 0; c.material.side = THREE.DoubleSide; pares.get(c.material).side = THREE.DoubleSide; cena.add(c); return c; });
  let abertura = 1, abrir = 1;
  const puxar = () => cortinas.forEach(c => { c.scale.x = 1 - .79 * abertura; });
  puxar();
  const sanefa = cortina(meia * 2, 1.15, material('#8f1509', .85, {relevo: T.trama(18, 2), forca: .25, veludo: true}), 22); sanefa.material.side = pares.get(sanefa.material).side = THREE.DoubleSide; sanefa.position.set(-meia, 6.45, .5); cena.add(sanefa);
  add(new THREE.BoxGeometry(meia * 2, .07, .05), material('#d9a441', .35, {metal: .75}), 0, 5.88, .62);
  const ribalta = soma('#ff8a3a', T.facho());
  for (let i = -2; i < 3; i++) add(new THREE.PlaneGeometry(3.4, 4.6), ribalta, i * 2.05, 3, .62);

  // piso em degraus, com fita de luz em cada um
  const piso = material('#ffffff', .96, {map: T.carpete([.03, .115, .1], [.24, .17, .06], 9, 1), relevo: pano, forca: .7});
  const passadeira = material('#ffffff', .96, {map: T.carpete([.42, .035, .02], [.68, .3, .08], 1, 1), relevo: pano, forca: .7}), fita = new THREE.MeshBasicMaterial({color: '#ffd873', toneMapped: false});
  add(new THREE.BoxGeometry(meia * 2, .2, PRIMEIRA), piso, 0, -.1, PRIMEIRA / 2 - .6);
  for (let f = 0; f < 10; f++) {
    const y = f * DEGRAU, z = PRIMEIRA + f * FILA;
    add(new THREE.BoxGeometry(meia * 2, .4, FILA), piso, 0, y - .2, z);
    add(new THREE.BoxGeometry(CORREDOR - .1, .02, FILA), passadeira, 0, y + .01, z);
    add(new THREE.BoxGeometry(CORREDOR - .1, .02, .022), fita, 0, y + .02, z - FILA / 2);
  }
  add(new THREE.BoxGeometry(meia * 2, .4, 1.8), piso, 0, 9 * DEGRAU - .2, fundoZ - .8);

  // paredes voltadas para dentro: vistas de cima elas somem, como numa casa de bonecas
  const latao = material('#c9912e', .32, {metal: .85}), cupula = new THREE.MeshBasicMaterial({color: '#ffd592', side: THREE.DoubleSide, toneMapped: false});
  const tecido = material('#0b463c', .9, {map: T.parede(3, 1), relevo: T.trama(60, 40), forca: .5}), ripa = material('#ffffff', .5, {map: T.madeira(.4, 1)});
  for (const s of [-1, 1]) {
    add(new THREE.PlaneGeometry(fundoZ + .3, 8), tecido, s * meia, 4, fundoZ / 2 - .15).rotation.y = -s * Math.PI / 2;
    for (let i = 0; i < 6; i++) {
      const z = 2.2 + i * 2.9, y = Math.max(0, (z - PRIMEIRA) / FILA * DEGRAU) * .7;
      for (let k = -2; k < 3; k++) add(new THREE.BoxGeometry(.1, 6.9, .07), ripa, s * (meia - .05), 3.9, z + 1.45 + k * .17);
      add(new THREE.CylinderGeometry(.17, .1, .34, 14, 1, true), cupula, s * (meia - .26), y + 2.8, z);
      add(new THREE.CylinderGeometry(.11, .05, .1, 14), latao, s * (meia - .26), y + 2.6, z);
    }
  }
  const teto = add(new THREE.PlaneGeometry(meia * 2, fundoZ + .3), material('#07302a', .92, {map: T.parede(2, 3)}), 0, 8, fundoZ / 2 - .15); teto.rotation.x = Math.PI / 2;
  const pontos = new THREE.InstancedMesh(new THREE.CircleGeometry(.05, 10), new THREE.MeshBasicMaterial({color: '#ffe9b0', toneMapped: false}), 90), m4 = new THREE.Matrix4();
  for (let i = 0; i < 90; i++) {
    m4.makeRotationX(Math.PI / 2).setPosition((i % 9 - 4) * 1.15, 7.97, 1.5 + (i / 9 | 0) * 1.7);
    pontos.setMatrixAt(i, m4);
  }
  cena.add(pontos);

  // luz indireta: arandelas banhando as paredes, rodapé aceso acompanhando os degraus, sanca no teto e fita no corredor
  const banhos = [], manchas = [], led = new THREE.MeshBasicMaterial({color: '#ffcf87', toneMapped: false});
  for (const s of [-1, 1]) {
    const lado = -s * Math.PI / 2;
    for (let i = 0; i < 6; i++) {
      const z = 2.2 + i * 2.9, y = Math.max(0, (z - PRIMEIRA) / FILA * DEGRAU) * .7 + 2.85;
      banhos.push([2.5, 4.6, s * (meia - .02), y + 2.25, z, 0, lado, 0, 1], [1.9, 2.3, s * (meia - .02), y - 1.2, z, 0, lado, Math.PI, .5]);
      manchas.push([.95, .95, s * (meia - .3), y, z, 0, lado, 0, .5]);
    }
    for (let f = -3; f < 10; f++) {
      const y = Math.max(0, f) * DEGRAU, z = PRIMEIRA + f * FILA;
      add(new THREE.BoxGeometry(.03, .03, FILA * .92), led, s * (meia - .06), y + .08, z);
      manchas.push([1.3, 2, s * (meia - .4), y + .015, z, -Math.PI / 2, 0, 0, .4]);
    }
    add(new THREE.BoxGeometry(.05, .05, fundoZ - .6), led, s * (meia - .45), 7.72, fundoZ / 2);
    manchas.push([3.4, fundoZ * 1.25, s * (meia - .9), 7.94, fundoZ / 2, Math.PI / 2, 0, 0, .3]);
  }
  for (let f = 0; f < 10; f++) manchas.push([CORREDOR * 1.5, 1, 0, f * DEGRAU + .025, PRIMEIRA + f * FILA - FILA / 2 + .25, -Math.PI / 2, 0, 0, .55]);
  const espalhar = (lista, mat) => {
    const m = new THREE.InstancedMesh(new THREE.PlaneGeometry(1, 1), mat, lista.length), o = new THREE.Object3D(), tom = new THREE.Color();
    lista.forEach(([l, a, x, y, z, rx, ry, rz, k], i) => { o.position.set(x, y, z); o.rotation.set(rx, ry, rz); o.scale.set(l, a, 1); o.updateMatrix(); m.setMatrixAt(i, o.matrix); m.setColorAt(i, tom.setScalar(k)); });
    cena.add(m); return m;
  };
  const claridade = espalhar(manchas, soma('#ffb866', luzRedonda)), fachos = espalhar(banhos, soma('#ffab57', T.facho()));

  // poltronas e público
  const especiais = op.especiais ?? new Map();
  const ids = op.assentos, comPoltrona = ids.filter(id => especiais.get(id) !== 'cadeirante'), comVaga = ids.filter(id => especiais.get(id) === 'cadeirante');
  const estofo = material('#ffffff', .78, {relevo: T.estofado(), forca: 2.2, veludo: true, tons: true}), CLARO = new THREE.Color(1, 1, 1), VINHO = new THREE.Color(.24, .045, .055);
  const poltronas = new THREE.InstancedMesh(geometriaPoltrona(), estofo, comPoltrona.length);
  // no lugar do cadeirante não há poltrona: há uma vaga marcada no piso e, quando alguém vai para ela, uma cadeira de rodas
  const vagas = new THREE.InstancedMesh(new RoundedBoxGeometry(.58, .06, 1, 1, .02).translate(0, .03, .02), material('#ffffff', .8), comVaga.length);
  const rodas = new THREE.InstancedMesh(geometriaCadeira(), material('#ffffff', .5, {metal: .2}), comVaga.length);
  const cabecas = new THREE.InstancedMesh(new THREE.SphereGeometry(.12, 9, 6).scale(.92, 1.16, 1.02), material('#ffffff', .9), ids.length);
  const ombros = new THREE.InstancedMesh(new THREE.CapsuleGeometry(.15, .22, 2, 8).rotateZ(Math.PI / 2), material('#ffffff', .9), ids.length);
  // quem projeta a sombra é um molde invisível de duas caixas por poltrona: a poltrona inteira dobraria o trabalho do quadro
  const moldes = new THREE.InstancedMesh(mergeGeometries([new THREE.BoxGeometry(.52, .74, .16).rotateX(.16).translate(0, .8, .29), new THREE.BoxGeometry(.6, .3, .5).translate(0, .52, .03)]), new THREE.MeshBasicMaterial({colorWrite: false, depthWrite: false}), comPoltrona.length);
  moldes.castShadow = true;
  for (const o of [rodas, cabecas, ombros]) o.castShadow = o.receiveShadow = true;
  poltronas.receiveShadow = true;
  vagas.receiveShadow = true;
  // sombra de contato: sem ela, as poltronas parecem flutuar
  espalhar(comPoltrona.map(id => { const q = posicao(id); return [.92, 1.15, q.x, q.y + .012, q.z + .12, -Math.PI / 2, 0, 0, 0]; }), new THREE.MeshBasicMaterial({map: luzRedonda, transparent: true, opacity: .8, depthWrite: false}));
  const cor = new THREE.Color(), oculto = new THREE.Matrix4().makeScale(0, 0, 0), altura = ids.map(() => 0);
  const roupas = ['#8e3f30', '#2b6072', '#94752f', '#5a3a5b', '#8f938a'], cabelos = ['#1c110e', '#321e13', '#121214', '#4c3320', '#6f5531'];
  let vista = null, pausado = false;
  // o nome de cada amigo paira sobre a poltrona dele; some para quem está sentado, para não tapar a tela
  const etiquetas = []; let nomeados = '';
  function nomear() {
    const grupos = new Map();
    for (const [id, a] of op.amigos ?? []) { const g = grupos.get(a.cor) ?? {...a, ids: []}; g.ids.push(id); grupos.set(a.cor, g); }
    const agora = JSON.stringify([...grupos.values()]);
    if (agora !== nomeados) {
      nomeados = agora;
      for (const s of etiquetas.splice(0)) { cena.remove(s); s.material.map.dispose(); s.material.dispose(); }
      for (const g of grupos.values()) {
        const l = Math.min(384, 84 + [...g.nome].length * 32), [c, d] = tela(l, 116), q = g.ids.map(posicao), degrau = etiquetas.length % 3; // vizinhos ficam em alturas diferentes
        d.fillStyle = g.cor; d.beginPath(); d.roundRect(0, 0, l, 92, 20); d.fill(); d.beginPath(); d.moveTo(l / 2 - 20, 90); d.lineTo(l / 2 + 20, 90); d.lineTo(l / 2, 114); d.fill();
        escrever(d, g.nome, l / 2, 70, l - 34, 68, COR.tinta);
        const s = new THREE.Sprite(new THREE.SpriteMaterial({map: textura(c), depthWrite: false, depthTest: false, toneMapped: false}));
        s.scale.set(l / 226, 116 / 226, 1); s.renderOrder = 9; s.position.set(q.reduce((n, p) => n + p.x, 0) / q.length, q[0].y + 1.85 + degrau * .5, q[0].z); etiquetas.push(s); cena.add(s);
      }
    }
    for (const s of etiquetas) s.visible = !vista;
  }
  function pintar() {
    let gente = 0;
    ids.forEach((id, i) => {
      const q = posicao(id), oc = op.ocupados.has(id), sel = op.escolhidos.has(id);
      const tipo = especiais.get(id), k = comVaga.indexOf(id);
      const amigo = op.amigos?.get(id);
      cor.set(sel ? COR.amarelo : amigo ? amigo.cor : oc ? '#2c5f55' : tipo ? '#fffdf6' : op.calor ? CALOR[nivel(id)] : '#f28fa5');
      if (k < 0) { const n = comPoltrona.indexOf(id); poltronas.setMatrixAt(n, id === vista ? oculto : m4.makeTranslation(q.x, q.y + altura[i], q.z)); poltronas.setColorAt(n, cor); }
      else {
        vagas.setMatrixAt(k, m4.makeTranslation(q.x, q.y, q.z)); vagas.setColorAt(k, cor);
        rodas.setMatrixAt(k, (oc || sel || amigo) && id !== vista ? m4.makeTranslation(q.x, q.y + .06, q.z) : oculto); rodas.setColorAt(k, cor);
      }
      if (!(oc || amigo) || id === vista) return;
      cabecas.setMatrixAt(gente, m4.makeTranslation(q.x + ((i * 7) % 5 - 2) * .012, q.y + 1.27 + (i * 3 % 4) * .012, q.z + .06));
      ombros.setMatrixAt(gente, m4.makeTranslation(q.x, q.y + .96, q.z + .08));
      cabecas.setColorAt(gente, cor.set(cabelos[(i * 3) % 5])); ombros.setColorAt(gente++, cor.set(amigo ? amigo.cor : roupas[(i * 7) % 5]));
    });
    nomear();
    cabecas.count = ombros.count = gente;
    for (const s of placas) s.visible = !vista;
    for (const o of [poltronas, vagas, rodas, cabecas, ombros]) { if (!o.count) continue; o.instanceMatrix.needsUpdate = true; o.instanceColor.needsUpdate = true; }
    moldes.instanceMatrix.copy(poltronas.instanceMatrix); moldes.instanceMatrix.needsUpdate = true; moldes.computeBoundingSphere();
    poltronas.computeBoundingSphere(); vagas.computeBoundingSphere(); r.shadowMap.needsUpdate = true; p.sujo = true;
  }
  // símbolo sobre cada lugar acessível e uma placa com o nome; somem para quem está sentado, para não tapar a tela
  const placas = [], por = (c, larg, x, y, z) => {
    const s = new THREE.Sprite(new THREE.SpriteMaterial({map: textura(c), depthWrite: false, toneMapped: false}));
    s.scale.set(larg, larg * c.height / c.width, 1); s.position.set(x, y, z); placas.push(s); cena.add(s);
  };
  for (const [id, tipo] of especiais) {
    const [c, g] = tela(96, 96), q = posicao(id);
    g.fillStyle = COR.tinta; g.beginPath(); g.roundRect(0, 0, 96, 96, 20); g.fill(); simbolo(g, tipo, 10, 10, 76, '#fffdf6');
    por(c, .5, q.x, q.y + 1.4, q.z);
  }
  for (const t of trechos(especiais)) por(placa(t.tipos), 2.3, t.x, t.y + (t.tipos.length > 1 ? 2.25 : 2), t.z - .5);

  // luz da sala, luz que volta da tela e feixe do projetor
  const ambiente = new THREE.HemisphereLight('#ffe7d6', '#0c4a40', 2.4); cena.add(ambiente);
  let espelho = null;
  p.aoRefazer = () => { espelho = reflexos(r, luzTela); cena.environment = espelho.texture; r.shadowMap.needsUpdate = true; p.sujo = true; };
  const sol = new THREE.DirectionalLight('#ffe2b8', 1.5); sol.position.set(3.5, 15, 5); sol.target.position.set(0, 1, 11); sol.castShadow = fisicos;
  Object.assign(sol.shadow.camera, {left: -7, right: 7, top: 9, bottom: -9, near: 1, far: 30}); sol.shadow.mapSize.set(1024, 1024); sol.shadow.bias = -.002; sol.shadow.normalBias = .03; sol.shadow.radius = 5; cena.add(sol, sol.target);
  const reflexo = new THREE.PointLight(luzTela, 60, 26, 1.5); reflexo.position.set(0, TELA.y, 1.4); cena.add(reflexo);
  const lente = new THREE.Vector3(0, 6.6, fundoZ - .4), cantos = [[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([x, y]) => new THREE.Vector3(x * TELA.l / 2, TELA.y + y * TELA.a / 2, .02));
  // várias cascas, uma dentro da outra, para a borda do feixe não virar uma linha
  const CASCAS = [.3, .45, .58, .7, .8, .88, .95, 1], meioTela = new THREE.Vector3(0, TELA.y, .02), noFeixe = (c, k) => meioTela.clone().lerp(c, k);
  const feixeG = new THREE.BufferGeometry().setFromPoints(CASCAS.flatMap(k => [0, 1, 2, 3].flatMap(i => [lente, noFeixe(cantos[i], k), noFeixe(cantos[(i + 1) % 4], k)])));
  feixeG.setAttribute('color', new THREE.Float32BufferAttribute(CASCAS.flatMap(() => [0, 1, 2, 3].flatMap(() => [1, 1, 1, .1, .1, .1, .1, .1, .1])), 3));
  const feixe = new THREE.Mesh(feixeG, new THREE.MeshBasicMaterial({color: luzTela, vertexColors: true, transparent: true, opacity: .05, blending: THREE.AdditiveBlending, side: THREE.DoubleSide, depthWrite: false, toneMapped: false})); cena.add(feixe);
  // poeira que só se vê dentro do feixe
  const graos = [], fases = [];
  for (let i = 0; i < 240; i++) { const a = (i * .618) % 1, x = (i * .7549) % 1 - .5, y = (i * .5698) % 1 - .5, k = a ** .7; graos.push(x * TELA.l * k * .92, lente.y + (TELA.y + y * TELA.a * .92 - lente.y) * k, lente.z * (1 - k)); fases.push((i * .37) % 1); }
  const poG = new THREE.BufferGeometry(); poG.setAttribute('position', new THREE.Float32BufferAttribute(graos, 3)); poG.setAttribute('fase', new THREE.Float32BufferAttribute(fases, 1));
  const tempo = {value: 0}, forcaPo = {value: 0}, corPo = {value: filme.cor};
  const po = new THREE.Points(poG, new THREE.ShaderMaterial({uniforms: {tempo, forcaPo, corPo, alto: {value: 1}}, transparent: true, depthWrite: false, blending: THREE.AdditiveBlending, toneMapped: false,
    vertexShader: 'attribute float fase; uniform float tempo, alto; varying float v; void main() { vec3 q = position + vec3(sin(tempo * .13 + fase * 40.), sin(tempo * .09 + fase * 70.), cos(tempo * .11 + fase * 55.)) * .22; vec4 m = modelViewMatrix * vec4(q, 1.); v = pow(.5 + .5 * sin(tempo * (.5 + fase) + fase * 60.), 3.); gl_Position = projectionMatrix * m; gl_PointSize = clamp(alto * .011 / -m.z, 1., 6.); }',
    fragmentShader: 'uniform float forcaPo; uniform vec3 corPo; varying float v; void main() { float d = length(gl_PointCoord - .5); gl_FragColor = vec4(corPo * forcaPo * v * smoothstep(.5, .1, d), 1.); }'}));
  po.frustumCulled = false; cena.add(po);
  cena.add(poltronas, moldes, vagas, rodas, cabecas, ombros); pintar();

  // no teste de som, a caixa que está tocando brilha
  const caixas = [0, 1].map(() => { const s = new THREE.Sprite(new THREE.SpriteMaterial({map: luzRedonda, color: '#ffd27a', transparent: true, blending: THREE.AdditiveBlending, depthTest: false, depthWrite: false, toneMapped: false})); s.visible = false; cena.add(s); return s; });
  let soando = 0;

  // sala acesa enquanto se escolhe; no escuro, só a tela ilumina
  let escuro = 0;
  const RIBALTA = new THREE.Color('#ff9c50');
  function luzes() {
    const e = escuro, acesa = 1 - e, k = fisicos ? .5 : 1, f = filme.forca * abertura;
    ambiente.intensity = (1.5 * acesa + .07) * k; sol.intensity = 2.6 * acesa;
    cena.environmentIntensity = .75 * acesa + .035 + .035 * f * e; pelo.value = .5 * acesa + .05 + .1 * f * e;
    estofo.color.lerpColors(CLARO, VINHO, e);
    claridade.material.opacity = .62 - e * .34; fachos.material.opacity = .85 - e * .73;
    cupula.color.set('#ffd592').multiplyScalar(1 - e * .72); led.color.set('#ffcf87').multiplyScalar(1 - e * .5); pontos.material.color.set('#ffe9b0').multiplyScalar(1 - e * .88);
    reflexo.color.copy(filme.cor); reflexo.intensity = (9 + e * 17) * f;
    for (const [m, a, b] of [[halo, .06, .17], [noPalco, .16, .4], [noTeto, .01, .07], [noPiso, .04, .12]]) { m.material.color.copy(filme.cor); m.material.opacity = (a + (b - a) * e) * f; }
    feixe.material.color.copy(filme.cor); feixe.material.opacity = (.004 + e * .006) * f; forcaPo.value = (.1 + e * .75) * f;
    ribalta.opacity = (1 - abertura) * (.05 + e * .13);
    // de cortina fechada, a mesma lâmpada faz a ribalta, no pé do palco
    const pe = 1 - abertura;
    reflexo.position.set(0, TELA.y - 2.4 * pe, 1.4 + 1.5 * pe); reflexo.color.lerp(RIBALTA, pe); reflexo.intensity += pe * (3 + e * 7);
  }
  p.aoRefazer(); luzes(); r.domElement.dataset.materiais = fisicos ? 'fisicos' : 'simples';

  // câmera: visão geral que gira ao arrastar, ou sentada em uma poltrona
  let giro = 0, inclina = .7, olharX = 0, olharY = 0, voo = null;
  const pos = new THREE.Vector3(), mira = new THREE.Vector3();
  function destino(aspecto) {
    const q = enquadrar(vista, aspecto, {giro, inclina, olharX, olharY});
    pos.copy(q.pos); mira.copy(q.mira);
    return q.fov;
  }
  p.aoRedimensionar = asp => { camera.fov = destino(asp); camera.position.copy(pos); camera.lookAt(mira); po.material.uniforms.alto.value = r.domElement.height; };
  const miraAtual = new THREE.Vector3();
  function voar() {
    olharX = olharY = 0;
    voo = {k: 0, de: camera.position.clone(), alvo: miraAtual.clone(), fov: camera.fov};
    if (parado) voo.k = 1;
    p.sujo = true;
  }
  miraAtual.copy(CENTRO);

  // A sessão: a cortina fecha, as luzes baixam, a cortina abre, vem a contagem e o filme começa
  let rito = null, audio = null, comSom = false, plano = -1;
  const deixa = (nome, n) => { if (comSom) audio?.tocar(nome, n); };
  const marcar = (nome, quando) => { if (rito.t >= quando && !rito.feitas.has(nome)) { rito.feitas.add(nome); return true; } return false; };
  function conduzir(t, dt) {
    rito.t += dt;
    abrir = rito.t < 5.4 ? 0 : 1;
    if (marcar('luz', 2.4)) deixa('luz');
    if (marcar('cortina', 5.4)) deixa('cortina');
    const c = rito.t - 9.4;
    if (c < 0) filme.apagar();
    else if (c < 5) { const n = 5 - Math.floor(c); filme.contar(t, n, c % 1); if (marcar('bip' + n, 9.4)) deixa('bip'); }
    else if (c < 6) filme.apagar();
    else { if (marcar('filme', 15.4)) { filme.recomecar(); deixa('abertura'); } filme.passar(t, dt); if (marcar('acorde' + Math.floor(rito.t / 6), 24)) deixa('acorde', ++plano); }
  }

  p.aoQuadro = (t, dt) => {
    let mexeu = false;
    ids.forEach((id, i) => {
      const quer = op.escolhidos.has(id) ? .12 : 0;
      if (Math.abs(altura[i] - quer) > .002) { altura[i] += (quer - altura[i]) * (parado ? 1 : Math.min(1, dt * 12)); mexeu = true; }
    });
    if (mexeu) pintar();
    const anda = !parado && !pausado;
    if (anda) { tempo.value = t; if (rito) conduzir(t, dt); else if (vista) filme.passar(t, dt); mexeu = true; }
    const quer = !vista ? 0 : rito && anda && rito.t < 2.4 ? .3 : 1;
    if (Math.abs(escuro - quer) > .004) { escuro += (quer - escuro) * (parado ? 1 : Math.min(1, dt * (rito ? 1.1 : 2.2))); mexeu = true; }
    if (Math.abs(abertura - abrir) > .001) { abertura += Math.sign(abrir - abertura) * Math.min(Math.abs(abrir - abertura), parado ? 1 : dt / (abrir ? 3.4 : 1.6)); puxar(); mexeu = true; }
    if (filme.iluminar(dt, parado)) mexeu = true;
    if (soando > 0) { soando = Math.max(0, soando - dt); for (const s of caixas) { s.material.opacity = Math.min(1, soando); s.scale.setScalar(1.3 + (parado ? 0 : Math.sin(t * 9) * .2)); if (!soando) s.visible = false; } mexeu = true; }
    if (mexeu) luzes();
    const fov = destino(camera.aspect);
    if (voo) {
      voo.k = Math.min(1, voo.k + dt / 1.5);
      const k = suave(voo.k);
      camera.position.lerpVectors(voo.de, pos, k); camera.position.y += Math.sin(k * Math.PI) * 1.1;
      miraAtual.lerpVectors(voo.alvo, mira, k); camera.fov = voo.fov + (fov - voo.fov) * k;
      if (voo.k === 1) voo = null;
      mexeu = true;
    } else {
      camera.position.copy(pos); miraAtual.copy(mira); camera.fov = fov;
      if (vista && anda) { camera.position.y += Math.sin(t * 1.15) * .004; miraAtual.y += Math.sin(t * .31) * .012; miraAtual.x += Math.sin(t * .23) * .02; } // respiração
    }
    camera.lookAt(miraAtual); camera.updateProjectionMatrix();
    return mexeu;
  };

  // arrastar gira; toque curto escolhe a poltrona
  const el = r.domElement, raio = new THREE.Raycaster(), rato = new THREE.Vector2();
  let toque = null;
  const alvoEm = e => {
    const c = el.getBoundingClientRect();
    rato.set((e.clientX - c.left) / c.width * 2 - 1, 1 - (e.clientY - c.top) / c.height * 2);
    raio.setFromCamera(rato, camera);
    const achou = raio.intersectObjects([poltronas, vagas])[0];
    return achou && (achou.object === vagas ? comVaga : comPoltrona)[achou.instanceId];
  };
  el.addEventListener('pointerdown', e => { if (!e.isPrimary) return; toque = {x: e.clientX, y: e.clientY, andou: 0}; });
  el.addEventListener('pointermove', e => {
    if (!toque) { if (e.pointerType === 'mouse') { const id = !vista && alvoEm(e); el.style.cursor = id && !op.ocupados.has(id) ? 'pointer' : 'grab'; } return; }
    if (!e.isPrimary) return;
    // com o dedo, arrastar na vertical é rolagem da página; só a horizontal gira a cena
    const dx = e.clientX - toque.x, dy = e.pointerType === 'mouse' ? e.clientY - toque.y : 0;
    toque.x = e.clientX; toque.y = e.clientY; toque.andou += Math.abs(dx) + Math.abs(dy);
    if (toque.andou < 6) return;
    el.setPointerCapture?.(e.pointerId);
    if (vista) { olharX = Math.max(-1.1, Math.min(1.1, olharX + dx * .004)); olharY = Math.max(-.5, Math.min(.5, olharY + dy * .003)); }
    else { giro = Math.max(-1.1, Math.min(1.1, giro - dx * .006)); inclina = Math.max(.3, Math.min(1.25, inclina + dy * .005)); }
    p.sujo = true;
  });
  const soltar = e => {
    if (toque && toque.andou < 6 && !vista && e.type === 'pointerup') { const id = alvoEm(e); if (id && !op.ocupados.has(id)) op.aoTocar?.(id); }
    toque = null;
  };
  el.addEventListener('pointerup', soltar); el.addEventListener('pointercancel', soltar);

  p.iniciar();
  const sentar = id => { if (id === vista) return; vista = id; filme.parar(); pintar(); voar(); op.aoMudarVista?.(id); };
  return {
    atualizar: pintar,
    vista: () => vista,
    pausar(v) { pausado = v; audio?.ligar(comSom && !v); },
    sentar,
    geral() { if (!vista) return; vista = null; filme.parar(); pintar(); voar(); op.aoMudarVista?.(null); },
    /** Mostra de onde vem o som: até dois pontos da sala. */
    soar(pontos) { caixas.forEach((s, i) => { s.visible = !!pontos[i]; if (pontos[i]) s.position.set(...pontos[i]); }); soando = pontos.length ? 1.1 : 0; p.sujo = true; },
    /** Começa (ou encerra) a sessão completa, vista da poltrona dada. Com atraso, em segundos, entra no ponto em que os amigos já estão. */
    sessao(id, atraso = 0) {
      if (!id) { rito = null; abrir = 1; filme.parar(); audio?.calar(); p.sujo = true; return; }
      sentar(id); rito = parado ? null : {t: atraso, feitas: new Set()}; plano = -1;
      // quem chega depois não ouve de uma vez as deixas que já passaram
      if (rito) for (const [nome, quando] of [['luz', 2.4], ['cortina', 5.4], ['filme', 15.4]]) if (atraso > quando + 1) rito.feitas.add(nome);
      if (atraso > 16) filme.recomecar(); p.sujo = true;
    },
    /** Precisa vir de um toque da pessoa: é a regra dos navegadores. Devolve se há som. */
    som(v) { comSom = v; if (v) audio ??= som(); audio?.ligar(v); return !!audio; },
    destruir() { audio?.destruir(); filme.destruir(); espelho?.dispose(); p.destruir(); }
  };
}
