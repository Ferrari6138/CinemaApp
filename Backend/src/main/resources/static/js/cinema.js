/* Comportamento das telas. Tudo funciona sem 3D: as cenas só acrescentam. */
const Cinema = (() => {
  const brl = n => n.toLocaleString('pt-BR', {style: 'currency', currency: 'BRL'});
  const com3d = () => window.Cine3D && Cine3D.temWebGL();
  // ponto de troca: a demonstração, sem servidor, põe aqui os seus amigos de exemplo
  const api = {juntos: enviar, exemplo: ''};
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
      cena = await Cine3D.fachada(raiz.querySelector('.cena'), {filmes, hora: raiz.dataset.hora ? Number(raiz.dataset.hora) : undefined, chegando: Number(raiz.dataset.chegando || 0), aoAbrir: id => { location.href = filmes.find(f => f.id === id).href; },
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

  async function enviar(caminho, corpo) {
    // sem cookie: o convite e a chave bastam. keepalive deixa o último aviso sair mesmo trocando de página
    const r = await fetch(caminho, {method: 'POST', credentials: 'omit', keepalive: true, headers: {'Content-Type': 'application/json'}, body: JSON.stringify(corpo)});
    const j = await r.json().catch(() => ({}));
    if (!r.ok) throw Object.assign(new Error(j.erro || 'O grupo não respondeu. Tente de novo.'), {status: r.status});
    return j;
  }

  // uma cor por pessoa, todas claras o bastante para a letra escura por cima
  const CORES = ['#6fa8e8', '#f08a4b', '#b89af0', '#45c4cf', '#ee86bd', '#a9c04a', '#d0a06c', '#7fd6a4'];

  /**
   * Ir junto: cada amigo no seu aparelho, todos na mesma sala.
   * s: {escolhidos, lista(), amigos, soltar(ids), ocupar(ids), pintar(), aoChamar(nome)}
   */
  function junto(raiz, s) {
    const sessao = raiz.dataset.sessao, painel = document.createElement('section'), um = q => painel.querySelector(q);
    painel.className = 'junto';
    painel.innerHTML = `<button type="button" class="bt claro" data-abrir aria-expanded="false" aria-controls="grupo">Ir junto com amigos</button>
      <div id="grupo" class="grupo" hidden>
        <div data-fora><p data-convite>Mande um link: cada um escolhe no próprio aparelho e todos se veem na sala, ao vivo.</p>
          <label for="apelido">Como seus amigos chamam você?</label><div class="linha"><input id="apelido" maxlength="20" autocomplete="nickname"><button type="button" class="bt" data-entrar-no-grupo>Criar convite</button></div></div>
        <div data-dentro hidden><div class="linha" data-link><input readonly aria-label="Link do convite"><button type="button" class="bt" data-enviar>Enviar convite</button></div>
          <ul class="gente" aria-label="Quem está no grupo"></ul>
          <p class="fraco" data-nota>Combinar não reserva: cada um garante a própria poltrona em Continuar.</p>
          <button type="button" class="bt claro mini" data-deixar>Sair do grupo</button></div>
      </div><p class="recado" role="status"></p>`;
    raiz.querySelector('.calor').after(painel);
    const abrir = um('[data-abrir]'), caixa = um('.grupo'), apelido = um('#apelido'), entrar = um('[data-entrar-no-grupo]'), link = um('[data-link] input');
    const guarda = 'junto:' + sessao, dizer = t => { um('.recado').textContent = t; };
    let grupo = null, convite = /[#&]junto=([\w-]+)/.exec(location.hash)?.[1] ?? null, base = null, antes = new Map(), relogio = 0, emCurso = false, pendente = null, falhas = 0;
    let inicio = 0, participa = false; // a sessão que alguém do grupo começou a viver

    const mostrar = v => { caixa.hidden = !v; abrir.setAttribute('aria-expanded', v); };
    abrir.addEventListener('click', () => { mostrar(caixa.hidden); if (!caixa.hidden && !grupo) apelido.focus(); });

    function comecar(g) {
      grupo = g; convite = null; base = null; antes = new Map(); falhas = 0;
      try { sessionStorage.setItem(guarda, JSON.stringify(g)); } catch { /* navegação sem armazenamento */ }
      if (/junto=/.test(location.hash)) history.replaceState(null, '', location.pathname + location.search);
      link.value = `${location.origin}/reservas/sessao/${sessao}#junto=${g.codigo}`;
      um('[data-fora]').hidden = true; um('[data-dentro]').hidden = false; um('[data-link]').hidden = !!api.exemplo; mostrar(true);
      if (api.exemplo) um('[data-nota]').textContent = api.exemplo;
      dizer(''); conversar();
    }
    function esquecer(recado) {
      grupo = null; clearTimeout(relogio); inicio = 0; participa = false; s.aoChamar(null);
      try { sessionStorage.removeItem(guarda); } catch { /* idem */ }
      s.amigos.clear(); s.pintar(); um('.gente').replaceChildren();
      um('[data-fora]').hidden = false; um('[data-dentro]').hidden = true; entrar.textContent = 'Criar convite'; dizer(recado);
    }
    entrar.addEventListener('click', async () => {
      const nome = apelido.value.trim();
      if (!nome) { dizer('Escreva como você quer aparecer para os amigos.'); return apelido.focus(); }
      entrar.disabled = true;
      try {
        const g = await api.juntos(convite ? `/juntos/${encodeURIComponent(convite)}/entrar` : '/juntos', {sessaoId: Number(sessao), nome});
        if (String(g.sessaoId) !== sessao) throw new Error('Este convite é de outra sessão.');
        comecar({codigo: g.codigo, chave: g.chave});
      } catch (e) {
        // convite vencido: a pessoa pode criar o próprio grupo sem sair daqui
        if (e.status === 404 && convite) { convite = null; entrar.textContent = 'Criar convite'; }
        dizer(e instanceof TypeError ? 'Sem contato com o cinema. Confira a internet e tente de novo.' : e.message);
      } finally { entrar.disabled = false; }
    });
    // Enter aqui entra no grupo, e não envia a compra
    apelido.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); entrar.click(); } });
    const compartilha = navigator.share && matchMedia('(pointer: coarse)').matches;
    if (!compartilha) um('[data-enviar]').textContent = 'Copiar link';
    um('[data-enviar]').addEventListener('click', async e => {
      const botao = e.currentTarget, pronto = t => { botao.textContent = t; setTimeout(() => { botao.textContent = 'Copiar link'; }, 2500); };
      if (compartilha) { navigator.share({title: raiz.dataset.titulo, text: `Vamos ver ${raiz.dataset.titulo}? Escolha a sua poltrona perto da minha:`, url: link.value}).catch(() => {}); return; }
      link.select();
      try { await navigator.clipboard.writeText(link.value); pronto('Link copiado'); } catch { pronto('Link selecionado'); }
    });
    um('[data-deixar]').addEventListener('click', () => { const g = grupo; esquecer('Você saiu do grupo.'); api.juntos(`/juntos/${g.codigo}/sair`, {chave: g.chave}).catch(() => {}); abrir.focus(); });

    async function conversar(extra) {
      clearTimeout(relogio);
      if (!grupo || !raiz.isConnected) return;
      if (emCurso) { pendente = {...pendente, ...extra}; return; }
      emCurso = true;
      const g = grupo, minhas = s.lista();
      try {
        const e = await api.juntos(`/juntos/${g.codigo}`, {chave: g.chave, poltronas: minhas, ...extra});
        if (falhas >= 3) dizer('De volta ao grupo.');
        falhas = 0; if (g === grupo) aplicar(e, minhas);
      } catch (e) {
        if (g === grupo && e.status === 404) esquecer(e.message);
        else if (++falhas === 3) dizer('Sem contato com o grupo. Tentando de novo.');
      }
      emCurso = false;
      if (pendente) { const p = pendente; pendente = null; return conversar(p); }
      clearTimeout(relogio); relogio = setTimeout(conversar, document.hidden ? 10000 : 2000 * Math.min(falhas + 1, 5));
    }

    function aplicar(e, minhas) {
      const recados = [], outros = e.pessoas.filter(p => !p.eu), eu = e.pessoas.find(p => p.eu);
      s.amigos.clear();
      for (const p of outros) for (const a of p.poltronas) s.amigos.set(a, {nome: p.nome, cor: CORES[p.cor % CORES.length]});
      // a poltrona fica com quem tocou primeiro
      const perdidas = minhas.filter(a => !eu?.poltronas.includes(a) && s.escolhidos.has(a));
      if (perdidas.length) { s.soltar(perdidas); recados.push(`${s.amigos.get(perdidas[0])?.nome ?? 'Outra pessoa'} chegou primeiro: ${perdidas.join(', ')}.`); }
      // vendas que aconteceram depois que a página abriu. As de antes já estão no mapa, e podem ser da própria pessoa
      const novas = base ? e.ocupadas.filter(a => !base.has(a)) : [];
      base = new Set(e.ocupadas);
      const vendidas = novas.filter(a => s.escolhidos.has(a));
      if (novas.length) s.ocupar(novas);
      if (vendidas.length) recados.push(`${vendidas.join(', ')} ${vendidas.length > 1 ? 'acabaram de ser vendidas' : 'acabou de ser vendida'}. Escolha outro lugar.`);
      const agora = new Map(outros.map(p => [p.cor, p]));
      for (const [cor, p] of agora) {
        const a = antes.get(cor), onde = p.poltronas.join(', ');
        if (!a) recados.push(`${p.nome} está no grupo${onde ? `, em ${onde}` : ''}.`);
        else if (p.comprando && !a.comprando) recados.push(`${p.nome} foi pagar.`);
        else if (onde !== a.poltronas.join(', ')) recados.push(onde ? `${p.nome} escolheu ${onde}.` : `${p.nome} soltou a poltrona.`);
      }
      for (const [cor, p] of antes) if (!agora.has(cor)) recados.push(`${p.nome} saiu.`);
      const mudou = recados.length || !um('.gente').childElementCount || eu?.poltronas.join() !== um('.gente').dataset.eu;
      antes = agora;
      if (recados.length) dizer(recados.join(' '));
      if (mudou) {
        um('.gente').dataset.eu = eu?.poltronas.join() ?? '';
        um('.gente').replaceChildren(...e.pessoas.map(p => {
          const li = document.createElement('li'), cor = document.createElement('i'), nome = document.createElement('b'), onde = document.createElement('span');
          cor.textContent = [...p.nome][0].toUpperCase(); cor.setAttribute('aria-hidden', 'true'); cor.style.setProperty('--amigo', p.eu ? '#ffc93c' : CORES[p.cor % CORES.length]);
          nome.textContent = p.eu ? `${p.nome} (você)` : p.nome;
          onde.textContent = (p.poltronas.join(', ') || 'escolhendo') + (p.comprando ? ', pagando' : '');
          li.append(cor, nome, onde); return li;
        }));
        s.pintar();
      }
      if (e.sessaoHa != null) { inicio = performance.now() - e.sessaoHa; s.aoChamar(participa ? null : e.quemComecou); }
      else if (inicio && performance.now() - inicio > 8000) { inicio = 0; participa = false; s.aoChamar(null); }
    }

    document.addEventListener('visibilitychange', () => { if (!document.hidden) conversar(); });
    raiz.addEventListener('submit', () => { if (grupo) api.juntos(`/juntos/${grupo.codigo}`, {chave: grupo.chave, poltronas: s.lista(), comprando: true}).catch(() => {}); });

    let salvo = null; try { salvo = JSON.parse(sessionStorage.getItem(guarda)); } catch { /* idem */ }
    if (salvo?.chave && (!convite || convite === salvo.codigo)) comecar(salvo);
    else if (convite) { mostrar(true); um('[data-convite]').textContent = 'Você foi convidado para escolher a poltrona junto com os amigos.'; entrar.textContent = 'Entrar no grupo'; document.fonts.ready.then(() => painel.scrollIntoView({block: 'center'})); }

    let espera = 0;
    return {
      mudou() { if (!grupo) return; clearTimeout(espera); espera = setTimeout(conversar, 200); },
      /** Há quantos segundos o grupo está vivendo a sessão. Se ninguém começou, quem chama começa. */
      chamar() {
        if (!grupo) return 0;
        participa = true; s.aoChamar(null);
        if (inicio && performance.now() - inicio < 60000) return (performance.now() - inicio) / 1000;
        inicio = performance.now(); conversar({comecar: true}); return 0;
      }
    };
  }

  async function sala(raiz) {
    const um = s => raiz.querySelector(s), botoes = [...raiz.querySelectorAll('.lugar')], campo = um('[name=assentos]');
    const ids = botoes.map(b => b.dataset.seat), ocupados = new Set(botoes.filter(b => b.disabled).map(b => b.dataset.seat));
    const escolhidos = new Set(campo.value.split(',').filter(a => ids.includes(a) && !ocupados.has(a)));
    const preco = Number(raiz.dataset.preco), leitura = um('[data-leitura]'), verSala = um('[data-geral]');
    let cena = vazio, guardar = () => {}, grupo = null;
    const amigos = new Map(), rotulos = new Map(botoes.map(b => [b, b.getAttribute('aria-label')])), VISTAS = ['', 'vista fraca', 'vista regular', 'vista boa', 'vista ótima'];
    const indisponiveis = () => new Set([...ocupados, ...amigos.keys()]);
    const especiais = new Map(botoes.filter(b => b.dataset.especial).map(b => [b.dataset.seat, b.dataset.especial]));
    const declaro = um('[data-declaro]'), marca = declaro?.querySelector('input'), nome = a => especiais.has(a) ? `${a} (${especiais.get(a)})` : a;
    const ordenar = () => [...escolhidos].sort((a, b) => a[0].localeCompare(b[0]) || a.slice(1) - b.slice(1));

    // o que cada poltrona do mapa diz: a vista, quando o mapa de calor está ligado, e o amigo que a escolheu
    function rotular() {
      for (const b of botoes) {
        const a = b.dataset.seat, amigo = amigos.get(a), n = op.calor && !b.disabled && !especiais.has(a) ? Cine3D.nivel(a) : 0;
        if (n) b.dataset.nivel = n; else delete b.dataset.nivel;
        if (amigo) { b.dataset.amigo = [...amigo.nome][0].toUpperCase(); b.style.setProperty('--amigo', amigo.cor); b.setAttribute('aria-disabled', 'true'); }
        else if (b.dataset.amigo) { delete b.dataset.amigo; b.style.removeProperty('--amigo'); b.removeAttribute('aria-disabled'); }
        b.setAttribute('aria-label', rotulos.get(b) + (amigo ? ', com ' + amigo.nome : '') + (n ? ', ' + VISTAS[n] : ''));
      }
    }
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
      cena.atualizar(); grupo?.mudou();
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
      if (amigos.has(id)) { const quem = document.createElement('b'); quem.textContent = amigos.get(id).nome; leitura.replaceChildren(quem, `escolheu a ${id}`); return; }
      if (escolhidos.delete(id)) { const outra = ordenar().at(-1); if (cena.vista() === id) outra ? cena.sentar(outra) : cena.geral(); ler(cena.vista()); }
      else { escolhidos.add(id); cena.sentar(id); ler(id); if (ouvindo) ouvir(id); }
      mostrar();
    }
    for (const b of botoes) b.addEventListener('click', () => tocar(b.dataset.seat));
    um('[data-melhores]')?.addEventListener('click', async () => {
      try { await carregarCenas(); } catch { return; }
      const n = Number(um('[data-quantos]').value), grupo = Cine3D.melhores(ids.filter(a => !especiais.has(a)), indisponiveis(), n, [...amigos.keys()]), aviso = um('[data-sem-grupo]');
      aviso.hidden = !!grupo;
      if (!grupo) { aviso.textContent = `Não há ${n} poltronas livres lado a lado nesta sala.`; return; }
      escolhidos.clear(); grupo.forEach(g => escolhidos.add(g));
      const meio = grupo[n >> 1]; cena.sentar(meio); mostrar(); ler(meio);
    });
    // mapa de calor: pinta as poltronas livres pela nota da vista, no mapa e na cena
    const calor = um('[data-calor]');
    calor?.addEventListener('click', async () => {
      try { await carregarCenas(); } catch { calor.disabled = true; calor.textContent = 'Melhores lugares indisponíveis'; return; }
      const liga = calor.getAttribute('aria-pressed') !== 'true';
      calor.setAttribute('aria-pressed', liga); um('[data-legenda-calor]').hidden = !liga; op.calor = liga;
      rotular(); cena.atualizar();
    });

    // o som da sala como ele chega em cada poltrona; funciona mesmo sem a cena em 3D
    let ouvindo = null;
    const botaoOuvir = document.createElement('button'), ouvido = document.createElement('p'), dizOuvido = document.createElement('span'), caixaDeSom = document.createElement('b');
    botaoOuvir.type = 'button'; botaoOuvir.className = 'bt claro'; botaoOuvir.textContent = 'Ouvir daqui';
    ouvido.className = 'ouvido'; ouvido.hidden = true; dizOuvido.setAttribute('role', 'status'); caixaDeSom.setAttribute('aria-hidden', 'true'); ouvido.append(dizOuvido, caixaDeSom);
    calor?.after(botaoOuvir); um('.calor')?.append(ouvido);
    function ouvir(id) {
      dizOuvido.textContent = `${especiais.has(id) ? 'Lugar' : 'Poltrona'} ${id}: ${Cine3D.acustica(id)} Use fones para sentir de onde vem.`; ouvido.hidden = false;
      ouvindo = Cine3D.ouvirDaqui(id, (nome, pontos = []) => {
        if (nome === null) { ouvindo = null; botaoOuvir.textContent = 'Ouvir daqui'; }
        caixaDeSom.textContent = nome ?? ''; cena.soar?.(pontos);
      });
      if (ouvindo) botaoOuvir.textContent = 'Parar o som'; else dizOuvido.textContent += ' Este navegador não toca o teste.';
    }
    botaoOuvir.addEventListener('click', async () => {
      if (ouvindo) return ouvindo.parar();
      try { await carregarCenas(); } catch { botaoOuvir.disabled = true; botaoOuvir.textContent = 'Som indisponível'; return; }
      const id = cena.vista() ?? ordenar().at(-1) ?? Cine3D.melhores(ids.filter(a => !especiais.has(a)), ocupados, 1)?.[0] ?? ids[ids.length >> 1];
      ouvir(id);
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
    const chave = 'poltronas:' + location.pathname + location.hash.replace(/[#&]junto=.*/, '');
    try {
      if (!escolhidos.size) for (const a of (sessionStorage.getItem(chave) || '').split(',')) if (ids.includes(a) && !ocupados.has(a)) escolhidos.add(a);
      raiz.addEventListener('submit', () => sessionStorage.removeItem(chave));
    } catch { /* navegação sem armazenamento */ }
    guardar = () => { try { sessionStorage.setItem(chave, campo.value); } catch { /* idem */ } };
    const op = {filme: {id: raiz.dataset.filme, titulo: raiz.dataset.titulo, imagem: raiz.dataset.imagem}, assentos: ids, ocupados, escolhidos, especiais, amigos, calor: false, aoTocar: tocar};
    mostrar(); ler(null);
    const chamado = document.createElement('button');
    chamado.type = 'button'; chamado.className = 'bt principal mini'; chamado.hidden = true; um('.comandos .linha').prepend(chamado);
    chamado.addEventListener('click', () => um('[data-viver]').click());
    if (raiz.dataset.sessao) grupo = junto(raiz, {
      escolhidos, amigos, lista: ordenar,
      soltar(lista) { const vista = cena.vista(); lista.forEach(a => escolhidos.delete(a)); if (lista.includes(vista)) { cena.geral(); ler(null); } mostrar(); },
      ocupar(lista) {
        for (const b of botoes) if (lista.includes(b.dataset.seat) && !b.disabled) { b.disabled = true; ocupados.add(b.dataset.seat); rotulos.set(b, rotulos.get(b) + ', ocupado'); }
        const minhas = lista.filter(a => escolhidos.has(a));
        if (minhas.length) this.soltar(minhas); else cena.atualizar();
        rotular();
      },
      pintar() { rotular(); cena.atualizar(); },
      // sem a sessão em 3D neste aparelho, não há para onde chamar
      aoChamar(nome) { chamado.hidden = !nome || um('[data-viver]').hidden; if (nome) chamado.textContent = `${nome} começou a sessão. Entrar`; }
    });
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
        ouvindo?.parar();
        trocar(true); tres.sessao(id, grupo?.chamar() ?? 0); som(true); ler(id); verSala.hidden = true; mostrarBotoes(); sair.focus();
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
  return Object.assign(api, {iniciar});
})();
