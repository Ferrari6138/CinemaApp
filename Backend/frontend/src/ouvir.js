import {posicao, medidas, MEDIDAS} from './sala.js';

// As caixas de som da sala, em metros, nos lugares onde um cinema as coloca
const {TELA, MEIA, FUNDO} = MEDIDAS, ALTO = 1.2, SOM = 343;
const FRENTE = {e: [-TELA.l / 2 + .6, TELA.y, .1], c: [0, TELA.y, .1], d: [TELA.l / 2 - .6, TELA.y, .1]};
const LADOS = [[-MEIA + .1, 4.6, 11], [MEIA - .1, 4.6, 11]], GRAVE = [0, .5, .8];
const orelhas = id => { const q = posicao(id); return [q.x, q.y + ALTO, q.z]; };
const longe = (a, b) => Math.hypot(a[0] - b[0], a[1] - b[1], a[2] - b[2]);

/** O que muda no som desta poltrona, em palavras: serve também para quem não pode ouvir o teste. */
export function acustica(id) {
  const o = orelhas(id), e = longe(o, FRENTE.e), d = longe(o, FRENTE.d), db = Math.abs(20 * Math.log10(d / e)), ms = Math.abs(d - e) / SOM * 1000, c = medidas(id).distancia;
  const lado = db < .8 ? 'os dois lados chegam juntos' : `o lado ${e < d ? 'esquerdo' : 'direito'} chega ${ms.toFixed(0)} milésimos de segundo antes`;
  return `${c < 9 ? 'Som direto, bem na sua frente' : c < 14 ? 'Som da tela e da sala em equilíbrio' : 'Som mais aberto, com o eco da sala'}, e ${lado}.`;
}

let contexto = null, atual = null;

/**
 * Toca um teste de caixas como ele chega nesta poltrona: direção, distância, atraso e eco.
 * aoSoar(nome, pontos) avisa qual caixa está tocando, e aoSoar(null) avisa que acabou. Devolve null se não houver som.
 * Precisa vir de um toque da pessoa.
 */
export function ouvirDaqui(id, aoSoar) {
  const Contexto = window.AudioContext || window.webkitAudioContext;
  if (!Contexto) return null;
  atual?.parar();
  const a = contexto ??= new Contexto(); a.resume();
  const o = orelhas(id), ouvinte = a.listener, t0 = a.currentTime + .15;
  const por = (alvo, nomes, v) => nomes.forEach((n, i) => { if (alvo[n]) alvo[n].setValueAtTime(v[i], a.currentTime); });
  if (ouvinte.positionX) { por(ouvinte, ['positionX', 'positionY', 'positionZ'], o); por(ouvinte, ['forwardX', 'forwardY', 'forwardZ'], [0, 0, -1]); por(ouvinte, ['upX', 'upY', 'upZ'], [0, 1, 0]); }
  else { ouvinte.setPosition(...o); ouvinte.setOrientation(0, 0, -1, 0, 1, 0); }

  const saida = a.createGain(), teto = a.createDynamicsCompressor(), eco = a.createConvolver(), sala = a.createGain();
  saida.gain.value = .9; saida.connect(teto); teto.connect(a.destination);
  const r = a.createBuffer(2, a.sampleRate * 1.3, a.sampleRate);
  for (let k = 0; k < 2; k++) { const d = r.getChannelData(k); for (let i = 0; i < d.length; i++) { const t = i / a.sampleRate; d[i] = t < .018 ? 0 : (Math.random() * 2 - 1) * Math.exp(-t * 5.2); } }
  eco.buffer = r; sala.gain.value = .22; eco.connect(sala); sala.connect(saida); // o eco é o mesmo em toda a sala; o som direto é que enfraquece
  const ruido = a.createBuffer(1, a.sampleRate, a.sampleRate); { const d = ruido.getChannelData(0); for (let i = 0; i < d.length; i++) d[i] = Math.random() * 2 - 1; }

  const caixa = ponto => {
    const p = a.createPanner(), atraso = a.createDelay(.2), entra = a.createGain();
    p.panningModel = 'HRTF'; p.distanceModel = 'inverse'; p.refDistance = 5; p.rolloffFactor = 1.1;
    if (p.positionX) { p.positionX.value = ponto[0]; p.positionY.value = ponto[1]; p.positionZ.value = ponto[2]; } else p.setPosition(...ponto);
    atraso.delayTime.value = longe(o, ponto) / SOM;
    entra.connect(atraso); atraso.connect(p); p.connect(saida); entra.connect(eco);
    return {entra, p};
  };
  const nota = (para, hz, t, dura, ganho, tipo = 'triangle') => { const s = a.createOscillator(), g = a.createGain(); s.type = tipo; s.frequency.value = hz; g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(ganho, t + .012); g.gain.exponentialRampToValueAtTime(.0001, t + dura); s.connect(g); g.connect(para); s.start(t); s.stop(t + dura + .05); };
  const sopro = (para, t, dura, hz, ganho) => { const s = a.createBufferSource(), f = a.createBiquadFilter(), g = a.createGain(); s.buffer = ruido; s.loop = true; f.type = 'bandpass'; f.frequency.value = hz; f.Q.value = .6; g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(ganho, t + Math.min(.01, dura / 4)); g.gain.exponentialRampToValueAtTime(.0001, t + dura); s.connect(f); f.connect(g); g.connect(para); s.start(t); s.stop(t + dura + .05); return {f, g}; };
  // um estalo, que o ouvido localiza bem, e duas notas
  const sinal = (pontos, t) => pontos.forEach(q => { const {entra} = caixa(q); sopro(entra, t, .09, 2600, .5); nota(entra, 523.25, t, .5, .3); nota(entra, 783.99, t + .16, .7, .3); });

  const roteiro = [['Esquerda', [FRENTE.e], 0], ['Centro', [FRENTE.c], 1.15], ['Direita', [FRENTE.d], 2.3], ['Laterais', LADOS, 3.45]];
  for (const [, pontos, t] of roteiro) sinal(pontos, t0 + t);
  // algo sai da tela, passa por cima de você e some no fundo
  const voo = caixa([-3, 2.5, .5]), de = [-3, 2.5, .5], ate = [2.5, 5, FUNDO + 2], inicio = t0 + 4.8, dura = 3;
  const vento = sopro(voo.entra, inicio, dura + .4, 500, .001);
  vento.g.gain.cancelScheduledValues(inicio); vento.g.gain.setValueAtTime(.05, inicio); vento.g.gain.linearRampToValueAtTime(1.5, inicio + dura * .55); vento.g.gain.linearRampToValueAtTime(.001, inicio + dura + .3);
  vento.f.frequency.setValueAtTime(900, inicio); vento.f.frequency.exponentialRampToValueAtTime(320, inicio + dura);
  if (voo.p.positionX) ['positionX', 'positionY', 'positionZ'].forEach((n, i) => { voo.p[n].setValueAtTime(de[i], inicio); voo.p[n].linearRampToValueAtTime(ate[i], inicio + dura); });
  roteiro.push(['Por cima de você', [], 4.8]);
  const baixo = caixa(GRAVE); nota(baixo.entra, 44, t0 + 8.1, 1.9, 1.1, 'sine'); nota(baixo.entra, 66, t0 + 8.1, 1.2, .4, 'sine'); roteiro.push(['Graves', [GRAVE], 8.1]);

  const avisos = roteiro.map(([nome, pontos, t]) => setTimeout(() => aoSoar?.(nome, pontos), 150 + t * 1000));
  const fim = (avisar = true) => { avisos.forEach(clearTimeout); clearTimeout(ultimo); if (atual !== eu) return; atual = null; saida.gain.setTargetAtTime(0, a.currentTime, .05); setTimeout(() => teto.disconnect(), 400); if (avisar) aoSoar?.(null); };
  const ultimo = setTimeout(fim, 10300), eu = atual = {parar: fim};
  return eu;
}
