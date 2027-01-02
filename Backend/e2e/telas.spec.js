const {test, expect} = require('@playwright/test');

const SENHA = 'Teste123';

/** Desliga o WebGL antes de a página carregar, como em um aparelho sem suporte. */
const semWebGL = page => page.addInitScript(() => {
  const original = HTMLCanvasElement.prototype.getContext;
  HTMLCanvasElement.prototype.getContext = function (tipo, ...resto) { return /webgl/.test(tipo) ? null : original.call(this, tipo, ...resto); };
});

/** Esconde que quem desenha é o processador: a cena começa com os materiais completos, como em um aparelho com placa de vídeo. */
const comPlaca = page => page.addInitScript(() => {
  const original = WebGL2RenderingContext.prototype.getExtension;
  WebGL2RenderingContext.prototype.getExtension = function (nome) { return nome === 'WEBGL_debug_renderer_info' ? null : original.call(this, nome); };
});

async function entrar(page, email, senha) {
  await page.goto('/auth/login');
  await page.fill('#username', email); await page.fill('#password', senha);
  await page.click('.ficha button[type=submit]');
  await page.waitForURL(u => !u.pathname.startsWith('/auth'));
}

async function novaPessoa(page) {
  const email = `e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`;
  await page.goto('/auth/register');
  await page.fill('#nome', 'Pessoa de Teste'); await page.fill('#email', email); await page.fill('#senha', SENHA);
  await page.click('.ficha button[type=submit]');
  await page.waitForURL('**/auth/login**');
  return email;
}

/** Nenhuma rolagem lateral da página. */
async function semSobra(page, onde) {
  await page.waitForLoadState(); // antes disso o estilo pode não ter chegado
  await page.evaluate(() => document.fonts.ready.then(() => 0)); // nem a letra, que é mais estreita que a reserva
  const culpados = await page.evaluate(() => {
    const l = document.documentElement.clientWidth;
    if (document.documentElement.scrollWidth <= l && document.body.scrollWidth <= l) return [];
    return [...document.querySelectorAll('body *')].filter(e => e.getBoundingClientRect().right > l + 1).slice(0, 5).map(e => e.tagName + '.' + e.className);
  });
  expect.soft(culpados, `rolagem lateral em ${onde}`).toEqual([]);
}

/** Botões, links de ação e campos com 44 px de altura; campos com fonte de 16 px. Links no meio de um texto corrido ficam de fora. */
async function toques(page, onde) {
  await page.waitForLoadState();
  await page.evaluate(() => Promise.all(document.getAnimations().filter(a => a.effect.getTiming().iterations !== Infinity).map(a => a.finished.catch(() => {}))));
  const pequenos = await page.evaluate(() => [...document.querySelectorAll('a[href],button,input:not([type=hidden]),select,textarea,summary')].filter(e => {
    if (e.matches('.lugar,.pular,.prosa p a,.dica a') || e.closest('[aria-hidden=true]')) return false;
    const alvo = e.matches('[type=checkbox]') ? e.closest('label') : e, c = alvo.getBoundingClientRect();
    if (!c.width || !c.height || getComputedStyle(e).visibility === 'hidden') return false;
    return c.height < 43.5 || (e.matches('input:not([type=checkbox]),select,textarea') && parseFloat(getComputedStyle(e).fontSize) < 16);
  }).map(e => `${e.tagName} "${(e.textContent || e.name).trim().slice(0, 30)}" ${Math.round(e.getBoundingClientRect().height)}px`));
  expect.soft(pequenos, `alvos pequenos em ${onde}`).toEqual([]);
}

async function conferir(page, url) {
  const resposta = await page.goto(url);
  expect(resposta.status(), url).toBeLessThan(400);
  await page.evaluate(() => document.fonts.ready);
  await semSobra(page, url); await toques(page, url);
  await page.evaluate(() => { document.documentElement.style.fontSize = '200%'; });
  await semSobra(page, url + ' com texto em 200%');
}

/** Escolhe poltronas livres, começando em um ponto diferente a cada teste para não disputar lugar com os outros. */
async function escolher(page, n) {
  const livres = await page.$$eval('.lugar:not(:disabled):not([data-especial])', b => b.map(x => x.dataset.seat));
  const i = Math.floor(Math.random() * (livres.length - n)), ids = livres.slice(i, i + n);
  for (const id of ids) await page.locator(`.lugar[data-seat="${id}"]`).click();
  return ids.sort((a, b) => a[0].localeCompare(b[0]) || a.slice(1) - b.slice(1));
}

const sessaoAoAcaso = async page => {
  await page.goto('/filmes');
  const s = await page.$$eval('.canhoto', a => a.map(x => x.getAttribute('href')));
  return s[Math.floor(Math.random() * s.length)];
};

test('telas abertas cabem e têm alvos de toque', async ({page}) => {
  for (const url of ['/filmes', '/filmes/1', '/reservas/sessao/1', '/filmes/em-breve', '/auth/login', '/auth/register', '/auth/forgot-password', '/auth/reset-password?token=x', '/privacidade']) await conferir(page, url);
});

test('telas da administração cabem e têm alvos de toque', async ({page}) => {
  await entrar(page, 'admin@cinema.com', 'Admin123');
  for (const url of ['/admin/dashboard', '/admin/filmes', '/admin/usuarios?busca=cinema.com', '/admin/cinemas', '/admin/cinemas/novo', '/admin/cinemas/1/lugares', '/admin/generos', '/admin/relatorios', '/admin/reservas?busca=e2e', '/filmes/1', '/filmes/editar/1', '/sessoes/nova/1', '/admin/reservas', '/ingressos', '/usuarios/perfil', '/usuarios/configuracoes']) await conferir(page, url);
});

test('sala: divisão da tela, poltronas ao alcance do dedo e rolagem', async ({page}) => {
  await page.goto('/reservas/sessao/1');
  await page.waitForSelector('.cena canvas');
  const {width, height} = page.viewportSize(), lado = width >= 900 || (width > height && width >= 560);
  const caixa = s => page.locator(s).first().boundingBox();
  const barra = await caixa('.fechar'), cena = await caixa('.palco'), botao = await caixa('[data-continuar]');
  expect(botao.y + botao.height, 'Continuar visível sem rolar').toBeLessThanOrEqual(height + 1);
  if (lado) expect((await caixa('.lado')).x).toBeGreaterThan(cena.x + cena.width - 2);
  else expect(cena.height + barra.height, 'cena e barra ocupam menos da metade').toBeLessThan(height / 2);

  // sentado, os botões e o texto da poltrona deixam a tela do cinema à vista
  await page.locator('[data-viver]:not([hidden])').waitFor({timeout: 60_000});
  const tocarSemRolar = () => page.evaluate(() => document.querySelector('[data-seat=F5]').click());
  await tocarSemRolar();
  await expect(page.locator('[data-geral]')).toBeVisible();
  expect((await caixa('[data-leitura]')).height, 'texto da poltrona sem virar uma coluna').toBeLessThan(80);
  const texto = await caixa('[data-leitura]'), botoes = await caixa('.comandos .linha');
  expect(botoes.height, 'botões em uma linha').toBeLessThan(60);
  const meio = cena.y + cena.height * .5; // onde fica a tela do cinema
  expect(texto.y + texto.height < meio || texto.y > meio, 'texto fora do meio da cena').toBe(true);
  await tocarSemRolar();

  const passo = await page.evaluate(() => {
    const p = s => document.querySelector(`[data-seat=${s}]`).getBoundingClientRect();
    return Math.min(p('B2').left - p('B1').left, p('C1').top - p('B1').top);
  });
  expect(passo, 'poltrona ao alcance do dedo').toBeGreaterThanOrEqual(width >= 390 ? 31.9 : 24);
  const lupa = page.locator('[data-ampliar-mapa]');
  if (width < 390) await expect(lupa).toBeVisible();
  if (await lupa.isVisible()) {
    await lupa.click();
    expect(await page.evaluate(() => document.querySelector('[data-seat=B2]').getBoundingClientRect().left - document.querySelector('[data-seat=B1]').getBoundingClientRect().left)).toBeGreaterThanOrEqual(44);
    await semSobra(page, 'mapa ampliado');
    await lupa.click();
  }

  // em um tablet alto, a página toda pode caber sem precisar encolher a cena
  const rola = await page.evaluate(() => document.documentElement.scrollHeight - innerHeight > document.querySelector('.palco').offsetHeight + 80);
  if (!lado && (rola || width < 600)) {
    await page.evaluate(() => scrollTo(0, 500));
    await expect(page.locator('.palco')).toHaveClass(/mini/);
    const visivel = await page.evaluate(() => { const c = document.querySelector('.palco').getBoundingClientRect(); return c.bottom - Math.max(0, c.top); });
    expect(visivel).toBeLessThan(120);
    await page.click('[data-ampliar]');
    await expect.poll(() => page.evaluate(() => Math.round(document.querySelector('.palco').getBoundingClientRect().top))).toBe(0);
    await page.waitForTimeout(400); // tempo de um segundo toque; antes disso o Playwright rola a página para reencontrar o botão
    await page.click('[data-ampliar]');
    await page.evaluate(() => scrollTo(0, 501)); // em máquina lenta, o toque do Playwright pode levar a página de volta ao topo
    await expect(page.locator('.palco')).toHaveClass(/mini/);
  }
  expect(await page.locator('.cena canvas').first().evaluate(c => getComputedStyle(c).touchAction)).toContain('pan-y');
  expect(await page.locator('meta[name=viewport]').getAttribute('content')).not.toMatch(/user-scalable|maximum-scale/);
});

test('girar o aparelho ou recarregar não perde as poltronas', async ({page}) => {
  await page.goto('/reservas/sessao/1');
  await page.waitForSelector('.cena canvas');
  const ids = (await escolher(page, 2)).join(',');
  const {width, height} = page.viewportSize();
  await page.setViewportSize({width: height, height: width});
  await expect(page.locator('[name=assentos]')).toHaveValue(ids);
  await semSobra(page, 'sala girada');
  await page.reload();
  await expect(page.locator('[name=assentos]')).toHaveValue(ids);
});

test('fachada: botões não cobrem o letreiro e os cartazes podem ser vistos', async ({page}) => {
  await page.goto('/filmes');
  await page.waitForSelector('.com-3d canvas');
  const f = await page.locator('.fachada').boundingBox(), b = await page.locator('.fachada .bt').first().boundingBox();
  expect(b.y, 'botões na faixa de baixo').toBeGreaterThan(f.y + f.height * .6);
  await expect(page.locator('.dica-arrasto')).toBeVisible({visible: f.width / f.height < 1.25});
});

test('lugar acessível: símbolo, nome e confirmação antes de reservar', async ({page}) => {
  await page.goto('/reservas/sessao/1');
  await page.waitForSelector('.cena canvas');
  const lugar = page.locator('.lugar[data-especial=cadeirante]').first(), declaro = page.locator('[data-declaro]');
  await expect(lugar).toHaveAttribute('aria-label', /para cadeirante/);
  await expect(lugar.locator('svg')).toBeVisible();
  await expect(page.locator('.legenda')).toContainText('Cadeirante');
  await expect(declaro).toBeHidden();
  await lugar.focus(); await page.keyboard.press('Enter');
  await expect(declaro).toBeVisible();
  await expect(page.locator('[data-escolha]')).toContainText('(cadeirante)');
  await semSobra(page, 'confirmação'); await toques(page, 'confirmação');
  await page.click('[data-continuar]');
  await expect(page).toHaveURL(/reservas\/sessao\/1$/); // sem marcar, o formulário não segue
  await declaro.locator('input').check();
  await page.click('[data-continuar]');
  await expect(page).toHaveURL(/auth\/login/);
});

test('sala em 3D fica abaixo de 80 mil triângulos por quadro', async ({page}) => {
  test.slow();
  await comPlaca(page); // conta a cena completa, com sombras
  await page.addInitScript(() => {
    let soma = 0; window.quadros = [];
    for (const [f, n, vezes] of [['drawArrays', 2], ['drawElements', 1], ['drawArraysInstanced', 2, 3], ['drawElementsInstanced', 1, 4]]) {
      const original = WebGL2RenderingContext.prototype[f];
      WebGL2RenderingContext.prototype[f] = function (...a) { if (a[0] === 4) soma += a[n] / 3 * (vezes ? a[vezes] : 1); return original.apply(this, a); };
    }
    const quadro = () => { if (soma) quadros.push(soma); soma = 0; requestAnimationFrame(quadro); }; requestAnimationFrame(quadro);
  });
  await page.goto('/reservas/sessao/1');
  await page.waitForSelector('.cena canvas');
  await page.locator('.lugar[data-especial=cadeirante]').first().click();
  await page.waitForTimeout(1500);
  // a mediana: ao abrir, dois desenhos podem cair no mesmo intervalo
  const n = await page.evaluate(() => quadros.sort((a, b) => a - b)[quadros.length >> 1]);
  expect(n).toBeGreaterThan(20_000); expect(n).toBeLessThan(80_000);
});

test('mapa de calor: começa desligado, tem legenda e texto, e volta ao normal', async ({page}) => {
  await page.goto('/reservas/sessao/1');
  await page.waitForSelector('.cena canvas');
  const botao = page.getByRole('button', {name: 'Ver melhores lugares'}), legenda = page.locator('[data-legenda-calor]'), f4 = page.locator('[data-seat=F4]');
  await expect(botao).toHaveAttribute('aria-pressed', 'false');
  await expect(legenda).toBeHidden(); expect(await page.locator('.lugar[data-nivel]').count()).toBe(0);
  await botao.click();
  await expect(legenda).toContainText('Ótima');
  if (await f4.isEnabled()) await expect(f4).toHaveAttribute('aria-label', 'Poltrona F4, vista ótima');
  expect(await page.locator('.lugar:disabled[data-nivel],.lugar[data-especial][data-nivel]').count()).toBe(0);
  await semSobra(page, 'mapa de calor'); await toques(page, 'mapa de calor');
  await botao.click();
  await expect(legenda).toBeHidden(); expect(await page.locator('.lugar[data-nivel]').count()).toBe(0);
  if (await f4.isEnabled()) await expect(f4).toHaveAttribute('aria-label', 'Poltrona F4');
});

for (const webgl of [true, false]) {
  test(`compra completa ${webgl ? 'com' : 'sem'} WebGL`, async ({page}) => {
    if (webgl) test.slow(); // sem placa de vídeo, o processador desenha o 3D e a compra demora mais
    const erros = [];
    page.on('pageerror', e => erros.push(e.message));
    if (!webgl) await semWebGL(page);
    const email = await novaPessoa(page), sessao = await sessaoAoAcaso(page);

    // escolhe como visitante; o login traz de volta para o mapa com a escolha
    await page.goto(sessao);
    await page.waitForSelector(webgl ? '.cena canvas:not(.plana)' : '.cena canvas.plana');
    const ids = await escolher(page, 2);
    await page.click('[data-continuar]');
    await page.fill('#username', email); await page.fill('#password', SENHA); await page.click('.ficha button[type=submit]');
    await expect(page.locator('[name=assentos]')).toHaveValue(ids.join(','));

    await page.click('[data-continuar]');
    await page.waitForSelector('.relogio');
    await semSobra(page, 'pagamento'); await toques(page, 'pagamento');
    await page.click('text=Simular pagamento');
    await expect(page.locator('.codigo')).toHaveText(/^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$/);
    await expect(page.locator('.fatos')).toContainText(ids.join(', '));
    await semSobra(page, 'ingresso'); await toques(page, 'ingresso');
    await page.goto('/reservas/minhas');
    await expect(page.locator('tbody tr')).toHaveCount(1);
    await semSobra(page, 'meus ingressos'); await toques(page, 'meus ingressos');
    expect(erros).toEqual([]);
  });
}

test('aparelho que leva mais de um segundo por quadro também ganha a cena mais leve', async ({page}) => {
  test.slow();
  // relógio de mentira: 1,2 s por quadro na resolução cheia, e menos conforme a cena diminui
  await page.addInitScript(() => {
    const rAF = window.requestAnimationFrame.bind(window); let t = 0;
    window.requestAnimationFrame = f => rAF(() => { const c = document.querySelector('.cena canvas'); f(t += 1200 * (c?.clientWidth ? (c.width / c.clientWidth) ** 2 : 1));
      if (c?.clientWidth && c.width !== 300) window.primeiroQuadro ??= c.width / c.clientWidth; }); // 300 é o canvas ainda sem medida
  });
  await page.goto('/reservas/sessao/1');
  await page.waitForSelector('.cena canvas');
  if (await page.locator('.cena canvas.plana').count()) test.skip(true, 'sem WebGL neste navegador');
  await expect.poll(() => page.locator('.cena canvas').evaluate(c => c.width / c.clientWidth), {timeout: 45_000}).toBeLessThan(.8);
  // e a página seguinte já começa leve, sem engasgar de novo
  // o passo só é guardado depois de alguns quadros que provam a melhora, e sem placa cada um pode levar mais de 1 s
  await expect.poll(() => page.evaluate(() => sessionStorage.getItem('cine3d-sala')), {timeout: 45_000}).not.toBeNull();
  await page.reload();
  await page.waitForSelector('.cena canvas');
  // vale o tamanho do primeiro quadro, e não o tempo que a máquina leva para montar a sala
  const primeiro = await page.waitForFunction(() => window.primeiroQuadro, null, {timeout: 45_000});
  expect(await primeiro.jsonValue()).toBeLessThan(.8);
});

test('a placa de vídeo cai e volta sem perder as poltronas', async ({page}) => {
  await page.goto('/reservas/sessao/1');
  await page.waitForSelector('.cena canvas');
  const ids = (await escolher(page, 2)).join(',');
  await page.evaluate(() => { window.placa = document.querySelector('.cena canvas').getContext('webgl2').getExtension('WEBGL_lose_context'); placa.loseContext(); });
  await expect(page.locator('.cena canvas.plana')).toBeVisible();
  await expect(page.locator('[name=assentos]')).toHaveValue(ids);
  await page.waitForTimeout(300);
  await page.evaluate(() => placa.restoreContext());
  await expect(page.locator('.cena canvas.plana')).toHaveCount(0);
  await expect(page.locator('.cena canvas')).toBeVisible();
  await expect(page.locator('[name=assentos]')).toHaveValue(ids);
});

test('ingresso abre sem internet e some do aparelho ao sair da conta', async ({page, context, browserName}) => {
  test.skip(browserName !== 'chromium', 'o Playwright só corta a rede do service worker no Chromium');
  await semWebGL(page);
  const email = await novaPessoa(page), sessao = await sessaoAoAcaso(page);
  await entrar(page, email, SENHA);
  await page.goto(sessao);
  await page.waitForSelector('.cena canvas.plana');
  await escolher(page, 1);
  await page.click('[data-continuar]');
  await page.click('text=Simular pagamento');
  await expect(page.locator('[data-sem-internet]')).toBeVisible();
  await semSobra(page, 'ingresso guardado');
  const ingresso = page.url(), codigo = await page.locator('.codigo').textContent();

  await context.setOffline(true);
  await page.goto(ingresso);
  await expect(page.locator('.codigo')).toHaveText(codigo);
  await expect(page.locator('.qr svg')).toBeVisible();
  await page.goto('/filmes');
  await expect(page.locator('h1')).toHaveText('Sem internet');
  await semSobra(page, 'sem internet'); await toques(page, 'sem internet');

  await context.setOffline(false);
  await page.goto('/reservas/minhas');
  await page.click('.menu summary'); await page.click('text=Sair');
  await page.waitForURL('**/auth/login**');
  await context.setOffline(true);
  await page.goto(ingresso);
  await expect(page.locator('h1')).toHaveText('Sem internet');
});

test('viver a sessão: enche a tela, prende o teclado e volta sem escolher poltrona', async ({page}) => {
  test.setTimeout(180_000);
  await page.goto('/reservas/sessao/1');
  const entrar = page.locator('[data-viver]'), sair = page.locator('[data-sair]'), palco = page.locator('.palco');
  await expect(entrar).toBeVisible({timeout: 60_000});
  await expect(sair).toBeHidden();
  await entrar.click();
  await expect(sair).toBeFocused();
  const [cena, janela] = await page.evaluate(() => { const c = document.querySelector('.palco').getBoundingClientRect(); return [[c.left, c.top, c.width, c.height], [0, 0, innerWidth, innerHeight]]; });
  cena.forEach((v, i) => expect(Math.abs(v - janela[i])).toBeLessThan(2));
  await toques(page, 'viver a sessão'); await semSobra(page, 'viver a sessão');
  expect(await page.evaluate(() => !!document.querySelector('[data-seat]').closest('[inert]')), 'o mapa atrás da cena não recebe foco').toBe(true);
  await page.keyboard.press('Escape');
  // o primeiro Esc pode ser gasto pelo navegador para sair da tela cheia; a página acompanha
  await expect(palco).not.toHaveClass(/imersivo/);
  await expect(entrar).toBeFocused();
  expect(await page.locator('[inert]').count()).toBe(0);
  expect(await page.locator('.escolhido').count()).toBe(0);
  await page.locator('[data-seat=E4]').click(); // o mapa segue funcionando
});

test('sem WebGL não se oferece viver a sessão', async ({page}) => {
  await semWebGL(page);
  await page.goto('/reservas/sessao/1');
  await expect(page.locator('.cena canvas')).toBeVisible({timeout: 60_000});
  await expect(page.locator('[data-viver]')).toBeHidden();
});

test('ir junto: dois aparelhos se veem, não disputam o lugar e sabem quem saiu', async ({page, browser}) => {
  await semWebGL(page);
  const contexto = await browser.newContext({viewport: page.viewportSize()}), amiga = await contexto.newPage();
  await semWebGL(amiga);
  await page.goto('/reservas/sessao/1');
  await page.getByRole('button', {name: 'Ir junto com amigos'}).click();
  await page.fill('#apelido', 'Ana <b>'); await page.getByRole('button', {name: 'Criar convite'}).click();
  await expect(page.locator('.gente li')).toHaveCount(1);
  await semSobra(page, 'grupo'); await toques(page, 'grupo');

  await amiga.goto(new URL(await page.inputValue('[data-link] input')).href);
  await expect(amiga.locator('[data-convite]')).toContainText('Você foi convidado');
  await semSobra(amiga, 'convite'); await toques(amiga, 'convite');
  await amiga.fill('#apelido', 'Bia'); await amiga.press('#apelido', 'Enter');
  await expect(amiga.locator('.gente')).toContainText('Ana <b>'); // o apelido é texto, nunca código
  expect(amiga.url()).not.toContain('junto=');

  const [a] = await escolher(amiga, 1), lugar = page.locator(`[data-seat="${a}"]`);
  await expect(lugar).toHaveAttribute('aria-label', new RegExp(`^(Poltrona) ${a}, com Bia$`));
  await lugar.dispatchEvent('click'); // aria-disabled: o Playwright não tocaria
  await expect(page.locator('[data-leitura]')).toContainText(`escolheu a ${a}`);
  await expect(lugar).toHaveAttribute('aria-pressed', 'false');

  // recarregar não tira a pessoa do grupo nem perde a escolha
  await amiga.reload();
  await expect(amiga.locator('.gente li')).toHaveCount(2); await expect(amiga.locator('[data-escolha]')).toHaveText(a);
  await amiga.getByRole('button', {name: 'Sair do grupo'}).click();
  await expect(page.locator('.recado')).toContainText('Bia saiu.');
  await expect(lugar).toHaveAttribute('aria-label', `Poltrona ${a}`);
  await contexto.close();
});

test('ouvir daqui: diz em texto como o som chega e pode parar', async ({page}) => {
  await semWebGL(page);
  await page.goto('/reservas/sessao/1');
  const b2 = page.locator('[data-seat=B2]'); await expect(b2).toBeVisible();
  if (await b2.isEnabled()) await b2.click();
  await page.getByRole('button', {name: 'Ouvir daqui'}).click();
  await expect(page.locator('.ouvido')).toContainText(/Poltrona [A-J]\d+: Som/);
  await semSobra(page, 'ouvir daqui'); await toques(page, 'ouvir daqui');
  // no WebKit do Linux pode não haver saída de som; o texto vem do mesmo jeito
  const parar = page.getByRole('button', {name: 'Parar o som'});
  if (await parar.count()) { await parar.click(); await expect(page.getByRole('button', {name: 'Ouvir daqui'})).toBeVisible(); }
});

test('fachada viva: de madrugada, com fila cheia, continua leve e sem erro', async ({page}) => {
  const erros = []; page.on('pageerror', e => erros.push(e.message));
  await page.route('**/filmes', async r => { const x = await r.fetch(); await r.fulfill({response: x, body: (await x.text()).replace(/data-hora="[^"]*"/, 'data-hora="2.5"').replace(/data-chegando="[^"]*"/, 'data-chegando="300"')}); });
  await page.goto('/filmes');
  await expect(page.locator('.fachada.com-3d')).toHaveCount(1, {timeout: 60_000});
  expect(erros).toEqual([]);
});
