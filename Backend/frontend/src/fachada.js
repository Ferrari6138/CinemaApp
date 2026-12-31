import {THREE, COR, palco, cartaz, tela, textura, escrever, semMovimento, suave, carregarFonte} from './base.js';

function calcada() {
  // calçada portuguesa em ondas
  const [c, g] = tela(512, 512);
  g.fillStyle = '#efe6da'; g.fillRect(0, 0, 512, 512); g.fillStyle = '#2b2433';
  for (let k = -1; k < 5; k++) {
    g.beginPath();
    for (let x = 0; x <= 512; x += 4) g.lineTo(x, k * 128 + Math.sin(x / 512 * Math.PI * 4) * 38);
    for (let x = 512; x >= 0; x -= 4) g.lineTo(x, k * 128 + 62 + Math.sin(x / 512 * Math.PI * 4) * 38);
    g.fill();
  }
  g.strokeStyle = 'rgba(120,100,110,.22)'; g.lineWidth = 1;
  for (let i = 0; i < 512; i += 16) { g.beginPath(); g.moveTo(i, 0); g.lineTo(i, 512); g.moveTo(0, i); g.lineTo(512, i); g.stroke(); }
  const t = textura(c); t.wrapS = t.wrapT = THREE.RepeatWrapping; return t;
}

function letreiro(l, a) {
  const [c, g] = tela(l, a), t = textura(c);
  return {t, escreva(cima, baixo) {
    g.fillStyle = '#fffdf6'; g.fillRect(0, 0, l, a);
    g.fillStyle = '#e4d9c8'; for (let y = a * .1; y < a; y += a * .2) g.fillRect(0, y, l, 3);
    escrever(g, cima, l / 2, a * .58, l * .92, a * .58, '#1c1326');
    escrever(g, baixo, l / 2, a * .9, l * .92, a * .26, '#c2270f');
    t.needsUpdate = true;
  }};
}

/** Fachada de um cinema de rua. op: {filmes: [{id, titulo, imagem, horario}], aoAbrir(id)} */
export async function fachada(alvo, op) {
  await carregarFonte();
  const p = palco(alvo, 40, {...op, nome: 'fachada'}), {cena, camera, r} = p, parado = semMovimento(), filmes = op.filmes;
  r.shadowMap.enabled = true; r.shadowMap.type = THREE.PCFSoftShadowMap; r.shadowMap.autoUpdate = false;
  const lambert = (cor, extra) => new THREE.MeshLambertMaterial({color: cor, ...extra}), basico = (cor, extra) => new THREE.MeshBasicMaterial({color: cor, ...extra});
  const add = (g, m, x = 0, y = 0, z = 0) => { const o = new THREE.Mesh(g, m); o.position.set(x, y, z); o.castShadow = o.receiveShadow = !(m.isMeshBasicMaterial); cena.add(o); return o; };
  const caixa = (l, a, f, m, x, y, z) => add(new THREE.BoxGeometry(l, a, f), m, x, y, z);

  // céu de fim de tarde
  const [ceu, gc] = tela(16, 512), grad = gc.createLinearGradient(0, 0, 0, 512);
  [[0, '#135e73'], [.45, '#4b9a9b'], [.72, '#f7c58c'], [.9, '#f79a74']].forEach(([k, c]) => grad.addColorStop(k, c));
  gc.fillStyle = grad; gc.fillRect(0, 0, 16, 512); cena.background = textura(ceu);
  [[-15, 11, '#2f7480'], [-11.6, 14, '#3a8289'], [11.4, 12.5, '#3a8289'], [15, 9.5, '#2f7480'], [19, 13, '#2a6a77'], [-19.5, 9, '#2a6a77']].forEach(([x, a, c], i) => {
    add(new THREE.BoxGeometry(3.4, a, 2), basico(c), x, a / 2, -7);
    for (let j = 0; j < 14; j++) if ((i * 5 + j * 7) % 3) add(new THREE.PlaneGeometry(.36, .5), basico('#ffd98a'), x - 1.1 + (j % 3) * 1.1, 2.6 + (j / 3 | 0) * 1.7, -5.98);
  });

  // prédio
  const rosa = lambert(COR.rosa), claro = lambert('#fff0e6'), verde = lambert(COR.verde), vermelho = lambert(COR.vermelho);
  caixa(20, 7.4, 2, rosa, 0, 3.7, -1); caixa(20.4, .35, 2.3, claro, 0, 7.5, -1);
  caixa(11, 1.5, 1.8, rosa, 0, 8.3, -1); caixa(11.3, .25, 2, claro, 0, 9.1, -1);
  caixa(6.4, 1.3, 1.6, rosa, 0, 9.8, -1); caixa(6.7, .25, 1.8, claro, 0, 10.5, -1);
  for (let i = -3; i <= 3; i++) caixa(.26, 5.6 - Math.abs(i) * .5, .5, claro, i * .72, 8.2 - Math.abs(i) * .25, .1);
  caixa(20, 1, 2.1, verde, 0, .5, -.96);
  for (const s of [-1, 1]) for (let i = 0; i < 3; i++) {
    const x = s * (4.6 + i * 2.15);
    const j = add(new THREE.CylinderGeometry(.62, .62, .1, 28).rotateX(Math.PI / 2), claro, x, 5.7, .03); j.castShadow = false;
    add(new THREE.CircleGeometry(.48, 28), basico('#ffdc8e'), x, 5.7, .09);
    caixa(.96, .06, .04, claro, x, 5.7, .11); caixa(.06, .96, .04, claro, x, 5.7, .11);
  }

  // entrada, com portas verdes e bilheteria
  add(new THREE.PlaneGeometry(6.4, 3.1), basico('#ffcf86'), 0, 1.6, .03);
  for (const s of [-1, 1]) for (let i = 0; i < 2; i++) {
    const x = s * (1.55 + i * 1.12);
    caixa(1.04, 2.7, .12, verde, x, 1.38, .12);
    add(new THREE.CircleGeometry(.27, 24), basico('#ffe2a6'), x, 1.95, .19);
    caixa(.05, .7, .08, lambert(COR.amarelo), x - s * .38, 1.2, .22);
  }
  const cab = add(new THREE.CylinderGeometry(.78, .78, 1.05, 8), vermelho, 0, .55, .75); cab.rotation.y = Math.PI / 8;
  const vidro = add(new THREE.CylinderGeometry(.7, .7, 1.15, 8), basico('#ffe9bd', {transparent: true, opacity: .3, depthWrite: false}), 0, 1.65, .75); vidro.rotation.y = Math.PI / 8;
  const capa = add(new THREE.CylinderGeometry(.5, .92, .35, 8), vermelho, 0, 2.4, .75); capa.rotation.y = Math.PI / 8;
  add(new THREE.CylinderGeometry(.16, .2, .42, 10), lambert('#3f8fa8'), 0, 1.36, .85); add(new THREE.SphereGeometry(.15, 14, 12), lambert('#8a5a3c'), 0, 1.72, .85);
  add(new THREE.PlaneGeometry(1.1, 1.1), basico('#c97f45'), 0, 1.66, .5);

  // marquise com o letreiro
  const forma = new THREE.Shape([[-3.9, 0], [3.9, 0], [3.1, 2.7], [-3.1, 2.7]].map(q => new THREE.Vector2(...q)));
  const marq = add(new THREE.ExtrudeGeometry(forma, {depth: 1.75, bevelEnabled: false}).rotateX(Math.PI / 2), vermelho, 0, 5.05, .02); marq.receiveShadow = false;
  const frente = letreiro(1240, 280), painel = add(new THREE.PlaneGeometry(5.9, 1.33), basico('#ffffff', {map: frente.t}), 0, 4.17, 2.74);
  for (const s of [-1, 1]) {
    const lado = letreiro(560, 280); lado.escreva('CINE', 'APP'); const len = Math.hypot(.8, 2.7);
    const o = add(new THREE.PlaneGeometry(len - .25, 1.33), basico('#ffffff', {map: lado.t}), s * 3.52, 4.17, 1.38); o.rotation.y = s * Math.atan2(2.7, .8);
  }
  add(new THREE.PlaneGeometry(6.6, 2.5).rotateX(Math.PI / 2), basico('#ffe3a3'), 0, 3.29, 1.3);

  // letreiro vertical
  caixa(.5, 5.4, 1.5, vermelho, 7.4, 8.6, .95);
  const [cv, gv] = tela(256, 920); gv.fillStyle = COR.vermelho; gv.fillRect(0, 0, 256, 920);
  [...'CINE'].forEach((l, i) => escrever(gv, l, 128, 205 + i * 215, 220, 230, '#fff6df'));
  for (const s of [-1, 1]) { const o = add(new THREE.PlaneGeometry(1.4, 5.2), basico('#ffffff', {map: textura(cv)}), 7.4 + s * .26, 8.6, .95); o.rotation.y = s * Math.PI / 2; }
  caixa(1.5, 5.4, .4, vermelho, -7.4, 8.6, .3);
  add(new THREE.PlaneGeometry(1.4, 5.2), basico('#ffffff', {map: textura(cv)}), -7.4, 8.6, .51);

  // lâmpadas
  const lampadas = [];
  for (let i = 0; i <= 26; i++) for (const y of [3.4, 4.95]) lampadas.push([-3.05 + i * 6.1 / 26, y, 2.8]);
  for (const s of [-1, 1]) for (let i = 1; i < 11; i++) for (const y of [3.4, 4.95]) lampadas.push([s * (3.12 + i * .072), y, 2.72 - i * .245]);
  for (let i = 0; i <= 20; i++) for (const x of [-8.12, -6.68]) lampadas.push([x, 5.95 + i * .265, .52]);
  const luzes = new THREE.InstancedMesh(new THREE.SphereGeometry(.058, 8, 8), basico('#ffffff'), lampadas.length), m4 = new THREE.Matrix4();
  lampadas.forEach((l, i) => luzes.setMatrixAt(i, m4.makeTranslation(...l)));
  const acesa = new THREE.Color('#fff0b8'), apagada = new THREE.Color('#e89a2c');
  const piscar = t => { lampadas.forEach((_, i) => luzes.setColorAt(i, (i + (t * 7 | 0)) % 3 ? acesa : apagada)); luzes.instanceColor.needsUpdate = true; };
  piscar(0); cena.add(luzes);

  // cartazes nas vitrines
  const vitrines = [], ordem = [4.55, -4.55, 6.75, -6.75, 8.85, -8.85];
  await Promise.all(filmes.slice(0, 6).map(async (f, i) => {
    const t = textura(await cartaz(f)), x = ordem[i];
    caixa(1.72, 2.5, .14, claro, x, 2.62, .07); caixa(1.9, .14, .3, vermelho, x, 3.95, .12);
    const o = add(new THREE.PlaneGeometry(1.5, 2.25), basico('#ffffff', {map: t}), x, 2.62, .16); o.userData.id = f.id; vitrines.push(o);
  }));
  painel.userData.letreiro = true;

  // rua
  const chao = calcada(); chao.repeat.set(9, 1.5);
  const passeio = add(new THREE.PlaneGeometry(44, 6.4).rotateX(-Math.PI / 2), lambert('#ffffff', {map: chao}), 0, 0, 3.2); passeio.castShadow = false;
  caixa(44, .2, .25, lambert('#cfc4b8'), 0, -.1, 6.5); add(new THREE.PlaneGeometry(60, 16).rotateX(-Math.PI / 2), lambert('#3a3145'), 0, -.2, 14.5);
  for (let i = -5; i < 6; i++) add(new THREE.PlaneGeometry(1.9, .16).rotateX(-Math.PI / 2), basico('#efd9a0'), i * 3.6, -.18, 10);

  // ipês amarelos
  const flor = [lambert('#ffc93c'), lambert('#ffb21f'), lambert('#ffdf70')];
  for (const [x, z, k] of [[-10.6, 4, 1.05], [10.8, 4.2, 1.15]]) {
    const t = add(new THREE.CylinderGeometry(.13, .22, 3.8, 8), lambert('#5a3b33'), x, 1.9, z); t.rotation.z = x > 0 ? .06 : -.05;
    for (let i = 0; i < 13; i++) {
      const a = i * 2.4, d = .35 + (i % 4) * .42;
      const b = add(new THREE.IcosahedronGeometry((.62 + (i * 7 % 5) * .1) * k, 1), flor[i % 3], x + Math.cos(a) * d * k, 4.4 + (i % 5) * .42 * k, z + Math.sin(a) * d * k); b.material.flatShading = true;
    }
    caixa(1.3, .12, 1.3, lambert('#6b4a3a'), x, .03, z);
  }
  const N = 90, petalas = new THREE.InstancedMesh(new THREE.CircleGeometry(.07, 5), lambert('#ffcf45', {side: THREE.DoubleSide}), N), obj = new THREE.Object3D();
  const caindo = Array.from({length: N}, (_, i) => ({x: (i % 2 ? 1 : -1) * (6.5 + (i * 37 % 50) / 9), z: 2 + (i * 53 % 40) / 9, f: (i * 29 % 100) / 100, chao: i % 3 === 0}));
  const vento = t => { caindo.forEach((q, i) => {
    const k = q.chao ? 1 : (q.f + t * .06) % 1;
    obj.position.set(q.x + Math.sin(t * .8 + i) * .5 * (1 - k), .03 + (1 - k) * 5, q.z); obj.rotation.set(k === 1 ? -Math.PI / 2 : t + i, k === 1 ? 0 : i, i); obj.updateMatrix(); petalas.setMatrixAt(i, obj.matrix);
  }); petalas.instanceMatrix.needsUpdate = true; };
  vento(0); cena.add(petalas);

  // luz
  cena.add(new THREE.HemisphereLight('#ffe6d2', '#5f4a6b', 2.5));
  const sol = new THREE.DirectionalLight('#ffd2a0', 2.1); sol.position.set(-9, 13, 15); sol.castShadow = true;
  Object.assign(sol.shadow.camera, {left: -14, right: 14, top: 14, bottom: -6}); sol.shadow.mapSize.set(2048, 2048); sol.shadow.bias = -.0006; sol.shadow.normalBias = .03; cena.add(sol);
  const quente = new THREE.PointLight('#ffb45c', 40, 11, 1.7); quente.position.set(0, 2.9, 2.2); cena.add(quente);
  r.shadowMap.needsUpdate = true;

  // letreiro troca de filme sozinho
  let atual = 0, trocar = 4.5;
  const mostrar = i => { atual = i % Math.max(1, filmes.length); const f = filmes[atual]; frente.escreva((f?.titulo || 'EM BREVE').toUpperCase(), (f?.horario || 'CINEMAAPP').toUpperCase()); p.sujo = true; };
  mostrar(0);

  const base = new THREE.Vector3(0, 2.4, 19), mira = new THREE.Vector3(0, 5, 0), rato = {x: 0, y: 0, vx: 0, vy: 0};
  let entrada = null, pausado = false, passeio3d = 0, alvoPasseio = 0, limite = 0, metros = 0;
  // cabe sempre a marquise com os dois cartazes vizinhos inteiros, e a calçada fica livre para os botões
  p.aoRedimensionar = asp => {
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
    piscar(t); vento(t);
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
