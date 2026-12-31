/* Comportamento das telas. Tudo funciona sem 3D: as cenas só acrescentam. */
const Cinema = (() => {
  const brl = n => n.toLocaleString('pt-BR', {style: 'currency', currency: 'BRL'});
  const com3d = () => window.Cine3D && Cine3D.temWebGL();
  const vazio = {atualizar() {}, sentar() {}, geral() {}, pausar() {}, vista: () => null};

  // as cenas chegam depois da página: programação, mapa e compra não esperam por elas
  let pedido = null;
  const carregarCenas = () => pedido ??= window.Cine3D ? Promise.resolve() : new Promise((ok, falhou) => {
    const s = document.createElement('script');
    s.src = document.body.dataset.cenas; s.onload = ok; s.onerror = () => { pedido = null; falhou(new Error('cenas não carregaram')); };
    document.head.append(s);
  });

  function pausa(botao, cena) {
    if (!botao) return;
    if (Cine3D.semMovimento()) return;
    botao.hidden = false;
    let parado = false;
    botao.addEventListener('click', () => {
      parado = !parado; cena().pausar(parado);
      botao.textContent = parado ? 'Retomar' : 'Pausar'; botao.setAttribute('aria-label', parado ? 'Retomar o movimento da cena' : 'Pausar o movimento da cena');
    });
  }

  async function fachada(raiz) {
    try { await carregarCenas(); } catch { return; }
    if (!com3d()) return;
    const filmes = JSON.parse(raiz.dataset.filmes || '[]');
    const comandos = raiz.querySelector('.comandos'), dica = document.createElement('p');
    dica.className = 'dica-arrasto'; dica.textContent = 'Deslize para ver os cartazes'; dica.hidden = true; comandos.prepend(dica);
    let cena = vazio;
    try {
      cena = await Cine3D.fachada(raiz.querySelector('.cena'), {filmes, aoAbrir: id => { location.href = filmes.find(f => f.id === id).href; },
        aoDeslizar: pode => { dica.hidden = !pode; }, comandos,
        aoPerder: () => raiz.classList.remove('com-3d'), aoVoltar: () => raiz.classList.add('com-3d')});
      raiz.classList.add('com-3d');
    } catch (e) { console.warn('Fachada 3D indisponível', e); return; }
    raiz.querySelector('[data-entrar]')?.addEventListener('click', e => {
      e.preventDefault();
      cena.entrar(() => document.getElementById('programacao').scrollIntoView({behavior: Cine3D.semMovimento() ? 'auto' : 'smooth'}));
    });
    pausa(raiz.querySelector('[data-pausar]'), () => cena);
  }

  async function sala(raiz) {
    const um = s => raiz.querySelector(s), botoes = [...raiz.querySelectorAll('.lugar')], campo = um('[name=assentos]');
    const ids = botoes.map(b => b.dataset.seat), ocupados = new Set(botoes.filter(b => b.disabled).map(b => b.dataset.seat));
    const escolhidos = new Set(campo.value.split(',').filter(a => ids.includes(a) && !ocupados.has(a)));
    const preco = Number(raiz.dataset.preco), leitura = um('[data-leitura]'), verSala = um('[data-geral]');
    let cena = vazio, guardar = () => {};
    const especiais = new Map(botoes.filter(b => b.dataset.especial).map(b => [b.dataset.seat, b.dataset.especial]));
    const declaro = um('[data-declaro]'), marca = declaro?.querySelector('input'), nome = a => especiais.has(a) ? `${a} (${especiais.get(a)})` : a;
    const ordenar = () => [...escolhidos].sort((a, b) => a[0].localeCompare(b[0]) || a.slice(1) - b.slice(1));

    function mostrar() {
      for (const b of botoes) b.setAttribute('aria-pressed', escolhidos.has(b.dataset.seat));
      const lista = ordenar();
      campo.value = lista.join(',');
      guardar();
      um('[data-escolha]').textContent = lista.length ? lista.map(nome).join(', ') : 'Escolha no mapa';
      // só pede a confirmação a quem escolheu um lugar acessível; o servidor confere de novo
      if (declaro) { const precisa = lista.some(a => especiais.has(a)); declaro.hidden = !precisa; marca.required = precisa; marca.disabled = !precisa; }
      um('[data-total]').textContent = brl(lista.length * preco);
      um('[data-continuar]').disabled = !lista.length;
      cena.atualizar();
    }
    function ler(id) {
      if (!leitura || !window.Cine3D) return;
      verSala.hidden = !cena.vista();
      if (!id) { leitura.innerHTML = '<b>Sala inteira</b>Toque em uma poltrona para ver o filme dali'; return; }
      const m = Cine3D.medidas(id);
      const como = m.lado > 13 ? 'vista de lado' : m.angulo > 58 ? 'bem perto da tela' : m.angulo > 34 ? 'tela grande e de frente' : 'vista da sala toda';
      leitura.innerHTML = `<b>${especiais.has(id) ? 'Lugar' : 'Poltrona'} ${id}</b>${especiais.has(id) ? 'Para ' + especiais.get(id) + ', ' : ''}${m.distancia.toFixed(0)} m da tela, ${como}`;
    }
    function tocar(id) {
      if (ocupados.has(id)) return;
      if (escolhidos.delete(id)) { const outra = ordenar().at(-1); if (cena.vista() === id) outra ? cena.sentar(outra) : cena.geral(); ler(cena.vista()); }
      else { escolhidos.add(id); cena.sentar(id); ler(id); }
      mostrar();
    }
    for (const b of botoes) b.addEventListener('click', () => tocar(b.dataset.seat));
    um('[data-melhores]')?.addEventListener('click', async () => {
      try { await carregarCenas(); } catch { return; }
      const n = Number(um('[data-quantos]').value), grupo = Cine3D.melhores(ids.filter(a => !especiais.has(a)), ocupados, n), aviso = um('[data-sem-grupo]');
      aviso.hidden = !!grupo;
      if (!grupo) { aviso.textContent = `Não há ${n} poltronas livres lado a lado nesta sala.`; return; }
      escolhidos.clear(); grupo.forEach(g => escolhidos.add(g));
      const meio = grupo[n >> 1]; cena.sentar(meio); mostrar(); ler(meio);
    });
    // mapa de calor: pinta as poltronas livres pela nota da vista, no mapa e na cena
    const calor = um('[data-calor]'), rotulos = new Map(botoes.map(b => [b, b.getAttribute('aria-label')])), VISTAS = ['', 'vista fraca', 'vista regular', 'vista boa', 'vista ótima'];
    calor?.addEventListener('click', async () => {
      try { await carregarCenas(); } catch { calor.disabled = true; calor.textContent = 'Melhores lugares indisponíveis'; return; }
      const liga = calor.getAttribute('aria-pressed') !== 'true';
      calor.setAttribute('aria-pressed', liga); um('[data-legenda-calor]').hidden = !liga; op.calor = liga;
      for (const b of botoes) {
        if (b.disabled || especiais.has(b.dataset.seat)) continue;
        const n = Cine3D.nivel(b.dataset.seat);
        if (liga) b.dataset.nivel = n; else delete b.dataset.nivel;
        b.setAttribute('aria-label', rotulos.get(b) + (liga ? ', ' + VISTAS[n] : ''));
      }
      cena.atualizar();
    });
    verSala.addEventListener('click', () => { cena.geral(); ler(null); });
    // em pé, a cena encolhe para uma faixa quando a pessoa rola até o mapa, e um botão a traz de volta
    const palco = um('.palco'), ampliar = um('[data-ampliar]');
    const encolher = () => {
      if (!palco.isConnected || palco.classList.contains('imersivo')) return;
      const grande = palco.classList.contains('grande'), topo = parseFloat(getComputedStyle(palco).top);
      palco.classList.toggle('mini', !grande && topo < 0 && palco.getBoundingClientRect().top <= topo + 2);
    };
    ampliar?.addEventListener('click', () => {
      const grande = palco.classList.toggle('grande');
      ampliar.textContent = grande ? 'Encolher a sala' : 'Ampliar a sala'; ampliar.setAttribute('aria-expanded', grande);
      encolher(); requestAnimationFrame(encolher);
    });
    addEventListener('scroll', () => { encolher(); requestAnimationFrame(encolher); }, {passive: true}); addEventListener('resize', encolher);

    // onde a poltrona fica menor que um dedo, o mapa pode crescer e rolar dentro do próprio quadro
    const quadro = um('.quadro'), lupa = um('[data-ampliar-mapa]');
    if (lupa) {
      const medir = () => { lupa.hidden = !quadro.classList.contains('ampliado') && botoes[1].getBoundingClientRect().left - botoes[0].getBoundingClientRect().left >= 44; };
      lupa.addEventListener('click', () => {
        const maior = quadro.classList.toggle('ampliado');
        lupa.textContent = maior ? 'Ver o mapa inteiro' : 'Ampliar mapa'; lupa.setAttribute('aria-pressed', maior);
        const alvo = botoes.find(b => escolhidos.has(b.dataset.seat));
        if (maior && alvo) quadro.scrollLeft = alvo.offsetLeft - quadro.clientWidth / 2;
      });
      new ResizeObserver(medir).observe(quadro);
    }

    // abrir ou fechar um dobrável pode recarregar a página: a escolha volta sozinha
    const chave = 'poltronas:' + location.pathname + location.hash;
    try {
      if (!escolhidos.size) for (const a of (sessionStorage.getItem(chave) || '').split(',')) if (ids.includes(a) && !ocupados.has(a)) escolhidos.add(a);
      raiz.addEventListener('submit', () => sessionStorage.removeItem(chave));
    } catch { /* navegação sem armazenamento */ }
    guardar = () => { try { sessionStorage.setItem(chave, campo.value); } catch { /* idem */ } };
    const op = {filme: {id: raiz.dataset.filme, titulo: raiz.dataset.titulo, imagem: raiz.dataset.imagem}, assentos: ids, ocupados, escolhidos, especiais, calor: false, aoTocar: tocar};
    mostrar(); ler(null);
    const area = um('.cena');
    area.classList.add('carregando');
    try { await carregarCenas(); } catch { raiz.classList.add('sem-cena'); return; }

    // a sessão em tela cheia: a cortina fecha, as luzes baixam e o filme começa, vistos da poltrona escolhida
    function viver(tres, semPlaca) {
      const entrar = um('[data-viver]'), botaoSom = um('[data-som]'), sair = um('[data-sair]');
      let dentro = false, semEscolha = false, relogio = 0, parados = [];
      const mostrarBotoes = () => { palco.classList.remove('quieto'); clearTimeout(relogio); if (dentro) relogio = setTimeout(() => palco.classList.add('quieto'), 4000); };
      const som = v => { const ha = tres.som(v); botaoSom.hidden = !dentro || !ha; botaoSom.textContent = v ? 'Desligar o som' : 'Ligar o som'; botaoSom.dataset.ligado = v ? '1' : ''; };
      function trocar(v) {
        dentro = v; palco.classList.toggle('imersivo', v); palco.classList.remove('mini', 'quieto');
        entrar.hidden = v; sair.hidden = !v;
        // com a tela cheia, o teclado e o leitor de tela não passeiam pela página que ficou atrás
        if (v) for (let e = palco; e !== document.body; e = e.parentElement) for (const i of e.parentElement.children) { if (i !== e && !i.inert) { i.inert = true; parados.push(i); } }
        else { parados.forEach(i => { i.inert = false; }); parados = []; }
      }
      entrar.addEventListener('click', () => {
        if (semPlaca()) return;
        const livres = ids.filter(a => !especiais.has(a));
        semEscolha = !cena.vista() && !escolhidos.size;
        const id = cena.vista() ?? ordenar().at(-1) ?? Cine3D.melhores(livres, ocupados, 1)?.[0] ?? ids[ids.length >> 1];
        trocar(true); tres.sessao(id); som(true); ler(id); verSala.hidden = true; mostrarBotoes(); sair.focus();
        palco.requestFullscreen?.().catch(() => {}); // onde não existe, como no iPhone, a cena ocupa a página
      });
      const encerrar = () => {
        if (!dentro) return;
        if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
        som(false); trocar(false); botaoSom.hidden = true; tres.sessao(null);
        if (semEscolha) cena.geral();
        ler(cena.vista()); clearTimeout(relogio); encolher(); entrar.focus({preventScroll: true});
      };
      sair.addEventListener('click', encerrar);
      botaoSom.addEventListener('click', () => som(!botaoSom.dataset.ligado));
      document.addEventListener('keydown', e => { if (e.key === 'Escape') encerrar(); else if (dentro) mostrarBotoes(); });
      document.addEventListener('fullscreenchange', () => { if (!document.fullscreenElement) encerrar(); });
      palco.addEventListener('pointermove', mostrarBotoes); palco.addEventListener('pointerdown', mostrarBotoes);
      sairDaSessao = encerrar;
      entrar.hidden = false;
    }

    // a sala em 3D e o desenho plano, que entra quando não há WebGL ou a placa de vídeo derruba a cena
    let tres = null, plana = null, querPlana = false, sairDaSessao = () => {};
    const usar = nova => { const v = cena.vista(); cena = nova; if (v !== nova.vista()) v ? nova.sentar(v) : nova.geral(); nova.atualizar(); ler(v); };
    async function mostrarPlana() {
      querPlana = true; sairDaSessao(); um('[data-viver]').hidden = true;
      plana ??= await Cine3D.salaPlana(area, op);
      area.classList.remove('carregando');
      // a placa pode ter voltado enquanto o desenho era preparado
      if (querPlana) usar(plana); else { plana?.destruir(); plana = null; }
    }
    async function voltarAo3d() { querPlana = false; um('[data-viver]').hidden = false; usar(tres); plana?.destruir(); plana = null; }
    if (com3d()) {
      try {
        tres = await Cine3D.sala(area, Object.assign(op, {aoPerder: mostrarPlana, aoVoltar: voltarAo3d}));
        area.classList.remove('carregando');
        if (!querPlana) usar(tres);
        pausa(um('[data-pausar]'), () => tres);
        viver(tres, () => querPlana);
        return;
      } catch (e) { console.warn('Sala 3D indisponível', e); }
    }
    await mostrarPlana();
  }

  function inclinar(el) {
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    const alvo = el.firstElementChild;
    el.addEventListener('pointermove', e => {
      const c = el.getBoundingClientRect();
      alvo.style.setProperty('--ry', ((e.clientX - c.left) / c.width - .5) * 18 + 'deg');
      alvo.style.setProperty('--rx', (.5 - (e.clientY - c.top) / c.height) * 12 + 'deg');
    });
    el.addEventListener('pointerleave', () => { alvo.style.removeProperty('--ry'); alvo.style.removeProperty('--rx'); });
  }

  function relogio(el) {
    const fim = Date.now() + Number(el.dataset.segundos) * 1000;
    const passo = () => {
      if (!el.isConnected) return clearInterval(id);
      const s = Math.max(0, Math.ceil((fim - Date.now()) / 1000));
      el.textContent = Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
      if (s) return;
      clearInterval(id);
      // quem decide é o servidor: ao recarregar, uma reserva vencida volta para o mapa
      setTimeout(() => el.dispatchEvent(new CustomEvent('venceu', {bubbles: true})), 1000);
    };
    const id = setInterval(passo, 1000); passo();
  }

  function copiar(botao) {
    const campo = document.getElementById(botao.dataset.copiar);
    botao.addEventListener('click', async () => {
      campo.select();
      try { await navigator.clipboard.writeText(campo.value); botao.textContent = 'Copiado'; }
      catch { botao.textContent = 'Selecionado'; } // sem HTTPS o navegador não deixa copiar por script
    });
  }

  // ações que não têm volta pedem um segundo toque
  function confirmar(form) {
    const botao = form.querySelector('[type=submit]'), texto = botao.textContent;
    let pronto = false;
    form.addEventListener('submit', e => {
      if (pronto) return;
      e.preventDefault(); e.stopImmediatePropagation(); pronto = true;
      botao.textContent = form.dataset.confirma; botao.classList.add('confirmar');
      setTimeout(() => { pronto = false; botao.textContent = texto; botao.classList.remove('confirmar'); }, 5000);
    });
  }

  function iniciar(raiz = document) {
    const cada = (s, f) => raiz.querySelectorAll(s).forEach(f);
    cada('[data-fachada]', fachada); cada('[data-sala]', sala); cada('[data-inclina]', inclinar);
    cada('[data-segundos]', relogio); cada('[data-copiar]', copiar); cada('form[data-confirma]', confirmar);
    cada('[data-imprimir]', b => b.addEventListener('click', () => print()));
    cada('select[data-envia]', s => s.addEventListener('change', () => s.form.requestSubmit()));
    // tabelas viram cartões no celular, com o nome da coluna em cada célula
    cada('table.cartoes', t => { const cab = [...t.querySelectorAll('th')].map(h => h.textContent); t.querySelectorAll('tbody tr').forEach(l => [...l.children].forEach((c, i) => { c.dataset.l = cab[i]; })); });
    // cartaz que não carrega dá lugar ao nome do filme
    cada('.cartaz img', i => { const troca = () => { const p = i.parentElement; p.classList.add('sem'); p.textContent = i.alt; }; if (i.complete && !i.naturalWidth) troca(); else i.addEventListener('error', troca); });
  }
  document.addEventListener('click', e => document.querySelectorAll('details.menu[open]').forEach(d => { if (!d.contains(e.target)) d.open = false; }));
  document.addEventListener('keydown', e => { if (e.key === 'Escape') document.querySelectorAll('details.menu[open]').forEach(d => { d.open = false; d.querySelector('summary').focus(); }); });
  return {iniciar};
})();
