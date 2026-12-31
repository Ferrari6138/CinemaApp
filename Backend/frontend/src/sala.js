import {THREE, COR, palco, cartaz, tela, textura, escrever, semMovimento, suave, carregarFonte} from './base.js';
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
export function melhores(todos, ocupados, n) {
  let melhor = null, pontos = -1;
  for (const a of todos) {
    const fila = a[0], c = +a.slice(1), grupo = Array.from({length: n}, (_, i) => fila + (c + i));
    if (grupo.some(g => !todos.includes(g) || ocupados.has(g))) continue;
    let p = grupo.reduce((s, g) => s + nota(g), 0) / n;
    if (n <= 5 && c <= 5 && c + n - 1 > 5) p -= .25;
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

// São até 100 poltronas por quadro: cada uma usa 444 triângulos, com quina chanfrada e brilho suave
function geometriaPoltrona() {
  const caixa = (l, a, p, x, y, z, giro = 0) => new RoundedBoxGeometry(l, a, p, 1, .05).rotateX(giro).translate(x, y, z);
  return mergeGeometries([
    caixa(.5, .16, .5, 0, .46, 0),
    caixa(.52, .74, .14, 0, .8, .29, .16),
    caixa(.07, .1, .5, -.29, .64, .02), caixa(.07, .1, .5, .29, .64, .02),
    new THREE.BoxGeometry(.12, .4, .3).toNonIndexed().translate(0, .2, .05)
  ]);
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

/** Trama fina de veludo e carpete, em relevo. */
function trama() {
  const [c, g] = tela(128, 128), d = g.createImageData(128, 128);
  for (let i = 0; i < 128 * 128; i++) { const v = 110 + ((i * 7919 + (i >> 7) * 104729) % 97) + (i % 2 ? 18 : 0); d.data.set([v, v, v, 255], i * 4); }
  g.putImageData(d, 0, 0);
  const t = new THREE.CanvasTexture(c); t.wrapS = t.wrapT = THREE.RepeatWrapping; t.repeat.set(3, 3); return t;
}

function tabuas() {
  const [c, g] = tela(512, 128);
  for (let i = 0; i < 8; i++) {
    g.fillStyle = ['#6b3525', '#743b2a', '#623022', '#7b4130'][i * 3 % 4]; g.fillRect(0, i * 16, 512, 16);
    g.fillStyle = '#3a1a12'; g.fillRect(0, i * 16, 512, 1); g.fillRect(i * 137 % 512, i * 16, 1, 16);
  }
  return textura(c);
}

/** Mancha de luz que se soma à superfície: a claridade indireta, sem o custo de mais uma lâmpada por ponto. */
function brilho() {
  const [c, g] = tela(128, 128), r = g.createRadialGradient(64, 64, 0, 64, 64, 64);
  r.addColorStop(0, 'rgba(255,255,255,1)'); r.addColorStop(.35, 'rgba(255,255,255,.42)'); r.addColorStop(1, 'rgba(255,255,255,0)');
  g.fillStyle = r; g.fillRect(0, 0, 128, 128);
  return textura(c);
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

function cortina(l, a, material) {
  const g = new THREE.PlaneGeometry(l, a, 60, 1), p = g.attributes.position;
  for (let i = 0; i < p.count; i++) p.setZ(i, Math.sin(p.getX(i) * 16) * .12);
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
  const [img, luzTela] = await imagemDaTela(op.filme);
  const p = palco(alvo, 45, {...op, nome: 'sala'}), {cena, camera} = p, parado = semMovimento();
  cena.background = new THREE.Color(COR.verdeFundo);

  // materiais físicos, cada um com o seu par simples para aparelhos que não dão conta
  const pares = new Map();
  let fisicos = !((navigator.deviceMemory ?? 8) <= 2 || (navigator.hardwareConcurrency ?? 8) <= 2);
  const material = (cor, aspero, {metal = 0, map = null, relevo = null, forca = 1} = {}) => {
    const rico = new THREE.MeshStandardMaterial({color: cor, roughness: aspero, metalness: metal, map, bumpMap: relevo, bumpScale: forca});
    const leve = new THREE.MeshLambertMaterial({color: cor, map});
    pares.set(rico, leve); pares.set(leve, rico);
    return fisicos ? rico : leve;
  };
  const trocarMateriais = () => { cena.traverse(o => { if (pares.has(o.material)) o.material = pares.get(o.material); }); fisicos = !fisicos; p.r.domElement.dataset.materiais = fisicos ? 'fisicos' : 'simples'; luzes(); p.sujo = true; };
  p.simplificar = () => { if (!fisicos) return null; trocarMateriais(); return trocarMateriais; };
  const tecido = trama(), veludo = material(COR.vermelho, .82, {relevo: tecido, forca: .6});
  const add = (g, m, x = 0, y = 0, z = 0) => { const o = new THREE.Mesh(g, m); o.position.set(x, y, z); cena.add(o); return o; };
  const fundoZ = FUNDO, meia = MEIA;

  // tela e parede da frente
  const mapa = textura(img);
  add(new THREE.PlaneGeometry(meia * 2, 8), material('#0b2621', .95), 0, 4, -.3);
  add(new THREE.BoxGeometry(TELA.l + .3, TELA.a + .3, .1), material('#0a0a0a', .5, {metal: .3}), 0, TELA.y, -.08);
  add(new THREE.PlaneGeometry(TELA.l, TELA.a), new THREE.MeshBasicMaterial({map: mapa}), 0, TELA.y, 0);
  for (const s of [-1, 1]) { const c = cortina(1.2, 6.6, veludo); c.position.set(s * 4.95, 3.3, .3); cena.add(c); }
  const sanefa = cortina(meia * 2, 1.1, material('#a82313', .82, {relevo: tecido, forca: .6})); sanefa.position.set(0, 6.3, .42); cena.add(sanefa);
  add(new THREE.BoxGeometry(9.4, .7, 1.5), material('#ffffff', .32, {map: tabuas()}), 0, .35, .7);

  // piso em degraus, com fita de luz em cada um
  const piso = material('#12463d', .55), carpete = material(COR.vermelho, .95, {relevo: tecido}), fita = new THREE.MeshBasicMaterial({color: COR.amarelo});
  add(new THREE.BoxGeometry(meia * 2, .2, PRIMEIRA), piso, 0, -.1, PRIMEIRA / 2 - .6);
  for (let f = 0; f < 10; f++) {
    const y = f * DEGRAU, z = PRIMEIRA + f * FILA;
    add(new THREE.BoxGeometry(meia * 2, .4, FILA), piso, 0, y - .2, z);
    add(new THREE.BoxGeometry(CORREDOR - .1, .02, FILA), carpete, 0, y + .01, z);
    add(new THREE.BoxGeometry(CORREDOR - .1, .03, .03), fita, 0, y + .02, z - FILA / 2);
  }
  add(new THREE.BoxGeometry(meia * 2, .4, 1.8), piso, 0, 9 * DEGRAU - .2, fundoZ - .8);

  // paredes voltadas para dentro: vistas de cima elas somem, como numa casa de bonecas
  const painel = material('#137463', .5);
  for (const s of [-1, 1]) {
    const parede = add(new THREE.PlaneGeometry(fundoZ + .3, 8), material(COR.verde, .78), s * meia, 4, fundoZ / 2 - .15);
    parede.rotation.y = -s * Math.PI / 2;
    for (let i = 0; i < 6; i++) {
      const z = 2.2 + i * 2.9, y = Math.max(0, (z - PRIMEIRA) / FILA * DEGRAU);
      add(new THREE.BoxGeometry(.12, 6.5, .5), painel, s * (meia - .06), 3.6, z);
      const luz = add(new THREE.CylinderGeometry(.2, .09, .5, 12, 1, true), new THREE.MeshBasicMaterial({color: '#ffdf8f', side: THREE.DoubleSide}), s * (meia - .28), y * .7 + 2.9, z);
      luz.name = 'arandela';
    }
  }
  const teto = add(new THREE.PlaneGeometry(meia * 2, fundoZ + .3), material('#0a3b34', .9), 0, 8, fundoZ / 2 - .15); teto.rotation.x = Math.PI / 2;
  const pontos = new THREE.InstancedMesh(new THREE.CircleGeometry(.05, 10), new THREE.MeshBasicMaterial({color: '#ffe9b0'}), 90), m4 = new THREE.Matrix4();
  for (let i = 0; i < 90; i++) {
    m4.makeRotationX(Math.PI / 2).setPosition((i % 9 - 4) * 1.15, 7.97, 1.5 + (i / 9 | 0) * 1.7);
    pontos.setMatrixAt(i, m4);
  }
  cena.add(pontos);

  // luz indireta: arandelas banhando as paredes, rodapé aceso acompanhando os degraus, sanca no teto e fita no corredor
  const manchas = [], mancha = (l, a, x, y, z, rx, ry, k) => manchas.push([l, a, x, y, z, rx, ry, k]);
  const led = new THREE.MeshBasicMaterial({color: '#ffcf87'});
  for (const s of [-1, 1]) {
    const lado = -s * Math.PI / 2;
    for (let i = 0; i < 6; i++) { const z = 2.2 + i * 2.9, y = Math.max(0, (z - PRIMEIRA) / FILA * DEGRAU) * .7 + 2.9; mancha(2.3, 3.6, s * (meia - .13), y + 1, z, 0, lado, .5); mancha(1.7, 2.2, s * (meia - .13), y - .9, z, 0, lado, .3); }
    for (let f = -3; f < 10; f++) {
      const y = Math.max(0, f) * DEGRAU, z = PRIMEIRA + f * FILA;
      add(new THREE.BoxGeometry(.04, .04, FILA * .92), led, s * (meia - .1), y + .1, z);
      mancha(1.5, 2, s * (meia - .55), y + .015, z, -Math.PI / 2, 0, .34);
    }
    add(new THREE.BoxGeometry(.05, .05, fundoZ - .6), led, s * (meia - .45), 7.72, fundoZ / 2);
    mancha(3.4, fundoZ * 1.25, s * (meia - .9), 7.94, fundoZ / 2, Math.PI / 2, 0, .3);
  }
  for (let f = 0; f < 10; f++) mancha(CORREDOR, .9, 0, f * DEGRAU + .025, PRIMEIRA + f * FILA - FILA / 2 + .2, -Math.PI / 2, 0, .5);
  const claridade = new THREE.InstancedMesh(new THREE.PlaneGeometry(1, 1), new THREE.MeshBasicMaterial({color: '#ffb866', map: brilho(), transparent: true, blending: THREE.AdditiveBlending, depthWrite: false}), manchas.length);
  { const o = new THREE.Object3D(), tom = new THREE.Color(); manchas.forEach(([l, a, x, y, z, rx, ry, k], i) => { o.position.set(x, y, z); o.rotation.set(rx, ry, 0); o.scale.set(l, a, 1); o.updateMatrix(); claridade.setMatrixAt(i, o.matrix); claridade.setColorAt(i, tom.setScalar(k)); }); }
  cena.add(claridade);

  // poltronas e público
  const especiais = op.especiais ?? new Map();
  const ids = op.assentos, comPoltrona = ids.filter(id => especiais.get(id) !== 'cadeirante'), comVaga = ids.filter(id => especiais.get(id) === 'cadeirante');
  const poltronas = new THREE.InstancedMesh(geometriaPoltrona(), material('#ffffff', .72, {relevo: tecido, forca: .5}), comPoltrona.length);
  // no lugar do cadeirante não há poltrona: há uma vaga marcada no piso e, quando alguém vai para ela, uma cadeira de rodas
  const vagas = new THREE.InstancedMesh(new RoundedBoxGeometry(.58, .06, 1, 1, .02).translate(0, .03, .02), material('#ffffff', .8), comVaga.length);
  const rodas = new THREE.InstancedMesh(geometriaCadeira(), material('#ffffff', .5, {metal: .2}), comVaga.length);
  const cabecas = new THREE.InstancedMesh(new THREE.SphereGeometry(.12, 9, 6), material('#ffffff', .9), ids.length);
  const ombros = new THREE.InstancedMesh(new THREE.CapsuleGeometry(.15, .22, 2, 8).rotateZ(Math.PI / 2), material('#ffffff', .9), ids.length);
  const cor = new THREE.Color(), oculto = new THREE.Matrix4().makeScale(0, 0, 0), altura = ids.map(() => 0);
  const roupas = ['#e06a4f', '#3f8fa8', '#e8b84a', '#8d5a8f', '#dfe3d8'], cabelos = ['#2a1a16', '#4a2c1c', '#1a1a1e', '#7a5232', '#b98a52'];
  let vista = null, pausado = false;
  function pintar() {
    ids.forEach((id, i) => {
      const q = posicao(id), oc = op.ocupados.has(id), sel = op.escolhidos.has(id);
      const tipo = especiais.get(id), k = comVaga.indexOf(id);
      cor.set(sel ? COR.amarelo : oc ? '#2c5f55' : tipo ? '#fffdf6' : op.calor ? CALOR[nivel(id)] : '#f28fa5');
      if (k < 0) { const n = comPoltrona.indexOf(id); poltronas.setMatrixAt(n, m4.makeTranslation(q.x, q.y + altura[i], q.z)); poltronas.setColorAt(n, cor); }
      else {
        vagas.setMatrixAt(k, m4.makeTranslation(q.x, q.y, q.z)); vagas.setColorAt(k, cor);
        rodas.setMatrixAt(k, oc || sel ? m4.makeTranslation(q.x, q.y + .06, q.z) : oculto); rodas.setColorAt(k, cor);
      }
      const gente = oc && id !== vista;
      cabecas.setMatrixAt(i, gente ? m4.makeTranslation(q.x + ((i * 7) % 5 - 2) * .012, q.y + 1.26, q.z + .06) : oculto);
      ombros.setMatrixAt(i, gente ? m4.makeTranslation(q.x, q.y + .96, q.z + .08) : oculto);
      cabecas.setColorAt(i, cor.set(cabelos[(i * 3) % 5])); ombros.setColorAt(i, cor.set(roupas[(i * 7) % 5]));
    });
    for (const p of placas) p.visible = !vista;
    for (const o of [poltronas, vagas, rodas, cabecas, ombros]) { if (!o.count) continue; o.instanceMatrix.needsUpdate = true; o.instanceColor.needsUpdate = true; }
    poltronas.computeBoundingSphere(); vagas.computeBoundingSphere(); p.sujo = true;
  }
  // símbolo sobre cada lugar acessível e uma placa com o nome; somem para quem está sentado, para não tapar a tela
  const placas = [], por = (c, larg, x, y, z) => {
    const s = new THREE.Sprite(new THREE.SpriteMaterial({map: textura(c), depthWrite: false}));
    s.scale.set(larg, larg * c.height / c.width, 1); s.position.set(x, y, z); placas.push(s); cena.add(s);
  };
  for (const [id, tipo] of especiais) {
    const [c, g] = tela(96, 96), q = posicao(id);
    g.fillStyle = COR.tinta; g.beginPath(); g.roundRect(0, 0, 96, 96, 20); g.fill(); simbolo(g, tipo, 10, 10, 76, '#fffdf6');
    por(c, .5, q.x, q.y + 1.4, q.z);
  }
  for (const t of trechos(especiais)) por(placa(t.tipos), 2.3, t.x, t.y + (t.tipos.length > 1 ? 2.25 : 2), t.z - .5);
  cena.add(poltronas, vagas, rodas, cabecas, ombros); pintar();

  // luz da sala, luz que volta da tela e feixe do projetor
  const ambiente = new THREE.HemisphereLight('#ffe7d6', '#0c4a40', 2.4); cena.add(ambiente);
  let espelho = null;
  p.aoRefazer = () => { espelho = reflexos(p.r, luzTela); cena.environment = espelho.texture; p.sujo = true; };
  const sol = new THREE.DirectionalLight('#fff1dc', 1.5); sol.position.set(4, 12, 14); cena.add(sol);
  const reflexo = new THREE.PointLight(luzTela, 60, 24, 1.6); reflexo.position.set(0, TELA.y, 2); cena.add(reflexo);
  const lente = new THREE.Vector3(0, 6.6, fundoZ - .4), cantos = [[-1, -1], [1, -1], [1, 1], [-1, 1]].map(([x, y]) => new THREE.Vector3(x * TELA.l / 2, TELA.y + y * TELA.a / 2, .02));
  const feixeG = new THREE.BufferGeometry().setFromPoints([0, 1, 2, 3].flatMap(i => [lente, cantos[i], cantos[(i + 1) % 4]]));
  const feixe = new THREE.Mesh(feixeG, new THREE.MeshBasicMaterial({color: luzTela, transparent: true, opacity: .05, blending: THREE.AdditiveBlending, side: THREE.DoubleSide, depthWrite: false})); cena.add(feixe);

  // sala acesa enquanto se escolhe; luz baixa quando a pessoa senta, e a tela passa a mandar
  let escuro = 0;
  function luzes() {
    const k = fisicos ? .55 : 1;
    ambiente.intensity = (2.4 - escuro * 1.75) * k; sol.intensity = 1.5 * (1 - escuro);
    cena.environmentIntensity = 1.1 - escuro * .75; feixe.material.opacity = .05 - escuro * .025;
    claridade.material.opacity = .5 + escuro * .35;
  }
  p.aoRefazer(); luzes(); p.r.domElement.dataset.materiais = fisicos ? 'fisicos' : 'simples';

  // câmera: visão geral que gira ao arrastar, ou sentada em uma poltrona
  let giro = 0, inclina = .7, olharX = 0, olharY = 0, voo = null;
  const pos = new THREE.Vector3(), mira = new THREE.Vector3();
  function destino(aspecto) {
    const q = enquadrar(vista, aspecto, {giro, inclina, olharX, olharY});
    pos.copy(q.pos); mira.copy(q.mira);
    return q.fov;
  }
  p.aoRedimensionar = asp => { camera.fov = destino(asp); camera.position.copy(pos); camera.lookAt(mira); };
  const miraAtual = new THREE.Vector3();
  function voar() {
    olharX = olharY = 0;
    voo = {k: 0, de: camera.position.clone(), alvo: miraAtual.clone(), fov: camera.fov};
    if (parado) voo.k = 1;
    p.sujo = true;
  }
  miraAtual.copy(CENTRO);

  p.aoQuadro = (t, dt) => {
    let mexeu = false;
    ids.forEach((id, i) => {
      const quer = op.escolhidos.has(id) ? .12 : 0;
      if (Math.abs(altura[i] - quer) > .002) { altura[i] += (quer - altura[i]) * (parado ? 1 : Math.min(1, dt * 12)); mexeu = true; }
    });
    if (mexeu) pintar();
    const quer = vista ? 1 : 0;
    if (Math.abs(escuro - quer) > .004) {
      escuro += (quer - escuro) * (parado ? 1 : Math.min(1, dt * 2.6)); mexeu = true;
      luzes();
    }
    const fov = destino(camera.aspect);
    if (voo) {
      voo.k = Math.min(1, voo.k + dt / 1.5);
      const k = suave(voo.k);
      camera.position.lerpVectors(voo.de, pos, k); camera.position.y += Math.sin(k * Math.PI) * 1.1;
      miraAtual.lerpVectors(voo.alvo, mira, k); camera.fov = voo.fov + (fov - voo.fov) * k;
      if (voo.k === 1) voo = null;
      mexeu = true;
    } else { camera.position.copy(pos); miraAtual.copy(mira); camera.fov = fov; }
    camera.lookAt(miraAtual); camera.updateProjectionMatrix();
    if (!parado && !pausado) { reflexo.intensity = (vista ? 75 : 45) + Math.sin(t * 2.3) * 7 + Math.sin(t * 5.1) * 4; mexeu = true; }
    return mexeu;
  };

  // arrastar gira; toque curto escolhe a poltrona
  const el = p.r.domElement, raio = new THREE.Raycaster(), rato = new THREE.Vector2();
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
  return {
    atualizar: pintar,
    vista: () => vista,
    pausar(v) { pausado = v; },
    sentar(id) { if (id === vista) return; vista = id; pintar(); voar(); op.aoMudarVista?.(id); },
    geral() { if (!vista) return; vista = null; pintar(); voar(); op.aoMudarVista?.(null); },
    destruir() { espelho?.dispose(); p.destruir(); }
  };
}
