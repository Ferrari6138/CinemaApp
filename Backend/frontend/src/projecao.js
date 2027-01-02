import {THREE, tela, textura, escrever} from './base.js';

/** A imagem na tela: o quadro do filme, um passeio pelo cartaz, a contagem de abertura ou nada. */
const QUADRO = 0, ARTE = 1, CONTAGEM = 2, APAGADA = 3;
// [centro x, centro y, largura do recorte] no começo e no fim de cada plano; cortes a cada 4 s ou mais, sem piscar
const PLANOS = [
  {cena: QUADRO, dura: 7},
  {cena: ARTE, dura: 5, de: [.5, .74, .95], ate: [.5, .62, .8]},
  {cena: ARTE, dura: 4.5, de: [.3, .55, .42], ate: [.42, .58, .5]},
  {cena: ARTE, dura: 4.5, de: [.68, .7, .5], ate: [.6, .66, .42]},
  {cena: ARTE, dura: 5.5, de: [.5, .5, .55], ate: [.5, .56, 1]}
];

function numeros() {
  const [c, g] = tela(1280, 256);
  for (let i = 0; i < 5; i++) escrever(g, String(i + 1), 128 + i * 256, 226, 230, 270, '#fff');
  return textura(c);
}

export function projecao(img, arte) {
  const u = {quadro: {value: textura(img)}, arte: {value: textura(arte)}, numeros: {value: numeros()}, cena: {value: QUADRO}, t: {value: 0}, luz: {value: 1}, grao: {value: 0},
    corte: {value: new THREE.Vector3(.5, .5, 1)}, zoom: {value: 0}, numero: {value: 5}, volta: {value: 0}, prop: {value: arte.width / arte.height / (img.width / img.height)}};
  const material = new THREE.ShaderMaterial({uniforms: u, toneMapped: false,
    vertexShader: 'varying vec2 vUv; void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.); }',
    fragmentShader: `varying vec2 vUv; uniform sampler2D quadro, arte, numeros; uniform float cena, t, luz, grao, zoom, numero, volta, prop; uniform vec3 corte;
      float acaso(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
      void main() {
        float passo = floor(t * 12.);
        vec2 p = vUv + (vec2(acaso(vec2(passo, 1.)), acaso(vec2(passo, 2.))) - .5) * .0016 * grao;
        vec3 c = vec3(0.);
        if (cena < .5) c = texture2D(quadro, (p - .5) * (1. - zoom * .07) + .5).rgb;
        else if (cena < 1.5) c = texture2D(arte, corte.xy + (p - .5) * vec2(corte.z, corte.z * prop)).rgb;
        else if (cena < 2.5) {
          vec2 d = (p - .5) * vec2(2.356, 1.); float r = length(d), a = fract(atan(d.x, d.y) / 6.2831853);
          c = vec3(.5, .47, .4) * (a < volta ? .5 : 1.);
          float traco = max(max(smoothstep(.006, .002, abs(d.x)), smoothstep(.006, .002, abs(d.y))), max(smoothstep(.007, .003, abs(r - .36)), smoothstep(.007, .003, abs(r - .41))));
          c = mix(c, vec3(.03), traco * .8);
          vec2 q = d / .62 + .5;
          if (q.x > 0. && q.x < 1. && q.y > 0. && q.y < 1.) c = mix(c, vec3(.02), texture2D(numeros, vec2((q.x + numero - 1.) / 5., q.y)).a);
          c *= 1. - .5 * step(.9985, acaso(vec2(floor(p.x * 260.), passo)));
        }
        vec2 m = vUv - .5;
        c *= 1. - dot(m, m) * .55;
        c += (acaso(vUv * 700. + passo) - .5) * .018 * grao * (cena > 2.5 ? 0. : 1.);
        gl_FragColor = vec4(max(c, 0.) * luz, 1.);
        #include <colorspace_fragment>
      }`});
  // a cor que cada recorte joga na sala
  const [mini, gm] = tela(24, 36); gm.drawImage(arte, 0, 0, 24, 36);
  const px = gm.getImageData(0, 0, 24, 36).data, cor = new THREE.Color(), alvo = new THREE.Color();
  let forca = 1, quer = 1, plano = 0, noPlano = 0, corDoQuadro = new THREE.Color('#ffffff');
  function medirCorte([x, y, l]) {
    const soma = [0, 0, 0]; let n = 0;
    for (let j = 0; j < 36; j++) for (let i = 0; i < 24; i++) {
      if (Math.abs(i / 24 - x) > l / 2 || Math.abs(1 - j / 36 - y) > l * u.prop.value / 2 + .02) continue;
      for (let k = 0; k < 3; k++) soma[k] += px[(j * 24 + i) * 4 + k] / 255; n++;
    }
    const maior = Math.max(.02, ...soma) / Math.max(1, n);
    alvo.setRGB(...soma.map(s => (s / Math.max(1, n) / maior) ** 1.6)); quer = .35 + maior * .8;
  }
  const parar = () => { u.cena.value = QUADRO; u.zoom.value = 0; u.luz.value = 1; u.grao.value = 0; plano = noPlano = 0; alvo.copy(corDoQuadro); quer = 1; };
  return {
    material, cor,
    luzDoQuadro(c) { corDoQuadro = c; cor.copy(c); alvo.copy(c); },
    get forca() { return forca; },
    parar,
    apagar() { u.cena.value = APAGADA; quer = 0; },
    /** n de 5 a 1; volta de 0 a 1 dentro do segundo */
    contar(t, n, volta) { u.t.value = t; u.cena.value = CONTAGEM; u.grao.value = 1; u.luz.value = 1; u.numero.value = n; u.volta.value = volta; alvo.set('#fff1d6'); quer = .8 - volta * .25; },
    recomecar() { plano = noPlano = 0; },
    passar(t, dt) {
      u.t.value = t; u.grao.value = 1;
      const p = PLANOS[plano]; noPlano += dt;
      const k = Math.min(1, noPlano / p.dura);
      u.cena.value = p.cena; u.zoom.value = k; u.luz.value = Math.min(1, noPlano / .5, Math.max(0, p.dura - noPlano) / .35 + .25);
      if (p.cena === ARTE) { u.corte.value.set(...p.de.map((v, i) => v + (p.ate[i] - v) * k)); if (noPlano === dt) medirCorte(p.de); }
      else if (noPlano === dt) { alvo.copy(corDoQuadro); quer = 1; }
      if (k === 1) { plano = (plano + 1) % PLANOS.length; noPlano = 0; }
    },
    /** Aproxima a luz da sala da luz da tela, sem salto. */
    iluminar(dt, direto) { const k = direto ? 1 : Math.min(1, dt * 5); cor.lerp(alvo, k); forca += (quer - forca) * k; return Math.abs(quer - forca) > .003; },
    destruir() { for (const n of ['quadro', 'arte', 'numeros']) u[n].value.dispose(); }
  };
}
