import {THREE, COR, tela, carregarFonte} from './base.js';
import {MEDIDAS, CALOR, posicao, enquadrar, imagemDaTela, nivel, simbolo, trechos, placa} from './sala.js';

/**
 * A mesma sala desenhada em canvas comum, para aparelhos sem WebGL ou quando a placa de vídeo falha.
 * Usa as medidas e a câmera da sala em 3D, e responde aos mesmos comandos.
 */
export async function salaPlana(alvo, op) {
  await carregarFonte();
  const [img] = await imagemDaTela(op.filme);
  const {TELA, FILA, PRIMEIRA, DEGRAU, MEIA, FUNDO} = MEDIDAS;
  const [c, g] = tela(1, 1), camera = new THREE.PerspectiveCamera(45, 1, .05, 120);
  c.setAttribute('aria-hidden', 'true'); c.className = 'plana';
  alvo.append(c);
  const especiais = op.especiais ?? new Map(), avisos = trechos(especiais).map(t => ({...t, arte: placa(t.tipos)}));
  let vista = null, alvos = [], marcado = false, fim = false;

  const ponto = (x, y, z) => { const v = new THREE.Vector3(x, y, z).project(camera); return [(v.x + 1) / 2 * c.width, (1 - v.y) / 2 * c.height]; };
  // corta o que está atrás dos olhos antes de projetar; sem isso, o piso perto da câmera se dobra sobre a cena
  const face = (cor, ...pts) => {
    const v = pts.map(p => new THREE.Vector3(...p).applyMatrix4(camera.matrixWorldInverse)), dentro = [], PERTO = -.1;
    v.forEach((a, i) => {
      const b = v[(i + 1) % v.length];
      if (a.z <= PERTO) dentro.push(a);
      if ((a.z <= PERTO) !== (b.z <= PERTO)) dentro.push(a.clone().lerp(b, (PERTO - a.z) / (b.z - a.z)));
    });
    g.fillStyle = cor; g.beginPath();
    for (const p of dentro) { p.applyMatrix4(camera.projectionMatrix); g.lineTo((p.x + 1) / 2 * c.width, (1 - p.y) / 2 * c.height); }
    g.fill();
  };

  function desenhar() {
    marcado = false;
    const l = alvo.clientWidth, a = alvo.clientHeight, k = Math.min(devicePixelRatio, 2);
    if (fim || !l || !a) return;
    c.width = l * k; c.height = a * k;
    const {pos, mira, fov} = enquadrar(vista, l / a);
    camera.position.copy(pos); camera.fov = fov; camera.aspect = l / a; camera.lookAt(mira); camera.updateProjectionMatrix(); camera.updateMatrixWorld();
    const perto = vista ? pos.z - .5 : FUNDO, chao = z => Math.max(0, (z - PRIMEIRA) / FILA * DEGRAU);
    g.fillStyle = COR.verdeFundo; g.fillRect(0, 0, c.width, c.height);
    if (vista) face('#0a3b34', [-MEIA, 8, 0], [MEIA, 8, 0], [MEIA, 8, perto], [-MEIA, 8, perto]);
    face('#0b2621', [-MEIA, 0, 0], [MEIA, 0, 0], [MEIA, 8, 0], [-MEIA, 8, 0]);
    for (const s of [-1, 1]) {
      face(vista ? '#0a4238' : COR.verde, [s * MEIA, 0, 0], [s * MEIA, 8, 0], [s * MEIA, 8, perto], [s * MEIA, chao(perto), perto]);
      face(COR.vermelho, [s * MEIA, .7, .1], [s * 4.35, .7, .1], [s * 4.35, 6, .1], [s * MEIA, 6, .1]);
    }
    face('#a82313', [-MEIA, 5.8, .2], [MEIA, 5.8, .2], [MEIA, 6.9, .2], [-MEIA, 6.9, .2]);
    face('#5b2b1f', [-4.7, 0, 1.4], [4.7, 0, 1.4], [4.7, .7, 1.4], [-4.7, .7, 1.4]);
    face('#7a3d2c', [-4.7, .7, 0], [4.7, .7, 0], [4.7, .7, 1.4], [-4.7, .7, 1.4]);
    // a imagem vai em tiras verticais, para acompanhar a perspectiva de quem senta de lado
    const tiras = 96, w = img.width / tiras;
    for (let i = 0; i < tiras; i++) {
      const x = -TELA.l / 2 + i * TELA.l / tiras, x2 = x + TELA.l / tiras;
      const [ax, ay] = ponto(x, TELA.y + TELA.a / 2, 0), [bx, by] = ponto(x2, TELA.y + TELA.a / 2, 0), [dx, dy] = ponto(x, TELA.y - TELA.a / 2, 0);
      g.setTransform((bx - ax) / w, (by - ay) / w, (dx - ax) / img.height, (dy - ay) / img.height, ax, ay);
      g.drawImage(img, i * w, 0, w, img.height, 0, 0, w * 1.25, img.height);
    }
    g.resetTransform();
    // piso e poltronas, de perto da tela até quem olha
    alvos = [];
    face('#12463d', [-MEIA, 0, 1.4], [MEIA, 0, 1.4], [MEIA, 0, Math.min(perto, PRIMEIRA - FILA / 2)], [-MEIA, 0, Math.min(perto, PRIMEIRA - FILA / 2)]);
    for (let f = 0; f < 10; f++) {
      const y = f * DEGRAU, z1 = PRIMEIRA + (f - .5) * FILA, z2 = Math.min(perto, z1 + FILA);
      if (z1 >= perto) break;
      face('#12463d', [-MEIA, y, z1], [MEIA, y, z1], [MEIA, y, z2], [-MEIA, y, z2]);
      face('#1c5b50', [-MEIA, y, z1], [MEIA, y, z1], [MEIA, y, z1 + .05], [-MEIA, y, z1 + .05]);
      face(COR.vermelho, [-.5, y, z1], [.5, y, z1], [.5, y, z2], [-.5, y, z2]);
      for (const id of op.assentos) {
        const q = posicao(id);
        if (id.charCodeAt(0) - 65 !== f || q.z + .3 >= perto) continue;
        const amigo = op.amigos?.get(id), oc = op.ocupados.has(id) || !!amigo, sel = op.escolhidos.has(id), alto = q.y + (sel ? .12 : 0);
        const [xe, meio] = ponto(q.x - .28, alto + .75, q.z + .3), [xd] = ponto(q.x + .28, alto + .75, q.z + .3), larg = xd - xe;
        const t = meio - larg * .78, b = meio + larg * .72, x1 = xe, x2 = xd;
        if (oc) {
          const [cx, cy] = ponto(q.x, q.y + 1.27, q.z);
          g.fillStyle = amigo?.cor ?? '#e06a4f'; g.beginPath(); g.ellipse(cx, cy + larg * .5, larg * .42, larg * .3, 0, 0, 7); g.fill();
          g.fillStyle = '#2a1a16'; g.beginPath(); g.arc(cx, cy, larg * .23, 0, 7); g.fill();
        }
        const tipo = especiais.get(id);
        g.fillStyle = sel ? COR.amarelo : amigo ? amigo.cor : oc ? '#2c5f55' : vista ? '#8d5468' : tipo ? '#fffdf6' : op.calor ? CALOR[nivel(id)] : '#f28fa5';
        g.beginPath(); g.roundRect(x1, t, larg, b - t, tipo === 'cadeirante' ? larg * .08 : [larg * .2, larg * .2, larg * .08, larg * .08]); g.fill();
        g.strokeStyle = '#00000038'; g.lineWidth = Math.max(1, larg * .03); g.stroke();
        if (!oc) alvos.push([id, x1 / k, t / k, x2 / k, b / k]);
      }
    }
    // por cima de tudo, para a fila de trás não cobrir os símbolos
    if (!vista) for (const [id, tipo] of especiais) {
      const q = posicao(id), [cx, cy] = ponto(q.x, q.y + 1.5, q.z), l = ponto(q.x + .26, q.y + 1.5, q.z)[0] - ponto(q.x - .26, q.y + 1.5, q.z)[0];
      g.fillStyle = COR.tinta; g.beginPath(); g.roundRect(cx - l / 2, cy - l / 2, l, l, l * .2); g.fill();
      simbolo(g, tipo, cx - l * .4, cy - l * .4, l * .8, '#fffdf6');
    }
    if (!vista) for (const t of avisos) {
      const [x1, y] = ponto(t.x - 1.15, t.y + 1.6, t.z - .5), [x2] = ponto(t.x + 1.15, t.y + 1.6, t.z - .5), l = x2 - x1;
      g.drawImage(t.arte, x1, y - l * t.arte.height / t.arte.width, l, l * t.arte.height / t.arte.width);
    }
  }
  const pedir = () => { if (!marcado) { marcado = true; requestAnimationFrame(desenhar); } };
  const ro = new ResizeObserver(pedir); ro.observe(alvo);
  c.addEventListener('click', e => {
    if (vista) return;
    const r = c.getBoundingClientRect(), x = e.clientX - r.left, y = e.clientY - r.top;
    const achou = alvos.findLast(([, x1, y1, x2, y2]) => x >= x1 && x <= x2 && y >= y1 && y <= y2);
    if (achou) op.aoTocar?.(achou[0]);
  });
  return {
    atualizar: pedir, vista: () => vista, pausar() {},
    sentar(id) { vista = id; pedir(); }, geral() { vista = null; pedir(); },
    destruir() { fim = true; ro.disconnect(); c.remove(); }
  };
}
