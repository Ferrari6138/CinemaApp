/** O som da sala, gerado no próprio navegador. Só existe depois de um toque da pessoa. */
export function som() {
  const Contexto = window.AudioContext || window.webkitAudioContext;
  if (!Contexto) return null;
  const c = new Contexto(), geral = c.createGain(), seco = c.createGain(), eco = c.createConvolver(), molhado = c.createGain();
  geral.gain.value = 0; seco.connect(geral); molhado.gain.value = .5; seco.connect(eco); eco.connect(molhado); molhado.connect(geral);
  const teto = c.createDynamicsCompressor(); geral.connect(teto); teto.connect(c.destination); // nunca estoura

  const amostra = (seg, f, canais = 1) => { const b = c.createBuffer(canais, c.sampleRate * seg, c.sampleRate); for (let k = 0; k < canais; k++) { const d = b.getChannelData(k); for (let i = 0; i < d.length; i++) d[i] = f(i / c.sampleRate, d[i - 1] || 0); } return b; };
  eco.buffer = amostra(2.4, t => (Math.random() * 2 - 1) * Math.exp(-t * 2.6), 2);
  const chiado = amostra(4, (t, antes) => (antes + .03 * (Math.random() * 2 - 1)) / 1.02);
  const branco = amostra(1, () => Math.random() * 2 - 1);
  const fonte = (buffer, tipo, hz, ganho, laco) => {
    const s = c.createBufferSource(), f = c.createBiquadFilter(), g = c.createGain();
    s.buffer = buffer; s.loop = laco; f.type = tipo; f.frequency.value = hz; g.gain.value = ganho; s.connect(f); f.connect(g); g.connect(seco); s.start();
    return {s, f, g};
  };
  fonte(chiado, 'lowpass', 260, .9, true); // ar da sala
  // projetor: 24 estalos por segundo, bem ao fundo
  const cliques = amostra(1, t => { const k = (t * 24) % 1; return k < .08 ? (Math.random() * 2 - 1) * (1 - k / .08) : 0; });
  const projetor = fonte(cliques, 'bandpass', 2300, 0, true);

  const nota = (hz, tipo, inicio, dura, ganho, ataque = .01) => {
    const o = c.createOscillator(), g = c.createGain(), t = c.currentTime + inicio;
    o.type = tipo; o.frequency.value = hz; g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(ganho, t + ataque); g.gain.exponentialRampToValueAtTime(.0001, t + dura);
    o.connect(g); o.start(t); o.stop(t + dura + .05);
    return g;
  };
  const deixas = {
    luz() { nota(62, 'sine', 0, .5, .5).connect(seco); const e = fonte(branco, 'lowpass', 500, .25, false); e.g.gain.exponentialRampToValueAtTime(.0001, c.currentTime + .12); },
    cortina() { const e = fonte(chiado, 'bandpass', 700, .0001, false), t = c.currentTime; e.g.gain.exponentialRampToValueAtTime(1.6, t + 1); e.f.frequency.linearRampToValueAtTime(1500, t + 2.6); e.g.gain.exponentialRampToValueAtTime(.0001, t + 3.6); projetor.g.gain.linearRampToValueAtTime(.05, t + 4); },
    bip() { nota(1000, 'sine', 0, .09, .12).connect(seco); },
    abertura() {
      const f = c.createBiquadFilter(), t = c.currentTime; f.type = 'lowpass'; f.frequency.setValueAtTime(90, t); f.frequency.exponentialRampToValueAtTime(1100, t + 2.2); f.frequency.exponentialRampToValueAtTime(160, t + 6.5); f.connect(seco);
      for (const hz of [36.7, 55, 55.3, 73.4, 110, 110.5, 164.8]) nota(hz, 'sawtooth', 0, 7, .07, 1.8).connect(f);
      nota(41, 'sine', 1.9, 3.5, .55, .04).connect(seco);
    },
    // um acorde lento a cada plano, para o filme não ficar mudo
    acorde(n) { for (const hz of [[110, 164.8, 220], [98, 146.8, 246.9], [87.3, 130.8, 220], [82.4, 123.5, 196]][n % 4]) nota(hz, 'triangle', 0, 6.5, .035, 1.6).connect(seco); }
  };
  return {
    tocar(qual, n) { if (c.state === 'running') deixas[qual](n); },
    ligar(v) { if (v) c.resume(); geral.gain.cancelScheduledValues(c.currentTime); geral.gain.setTargetAtTime(v ? .75 : 0, c.currentTime, .15); },
    calar() { projetor.g.gain.cancelScheduledValues(c.currentTime); projetor.g.gain.setTargetAtTime(0, c.currentTime, .2); },
    destruir() { c.close(); }
  };
}
