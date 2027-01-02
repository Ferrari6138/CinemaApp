const {defineConfig} = require('@playwright/test');

// cada tamanho pedido no projeto; toque ligado em tudo que não é computador
const TAMANHOS = {
  'celular-pequeno': [320, 568], 'celular-360': [360, 640], 'celular-390': [390, 844], 'celular-430': [430, 932],
  'deitado-667': [667, 375], 'deitado-844': [844, 390], 'dobravel-fechado': [344, 882], 'dobravel-aberto': [720, 840],
  'tablet-768': [768, 1024], 'tablet-820': [820, 1180], 'tablet-deitado': [1024, 768], 'computador': [1366, 820]
};
const placa = ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'];
const webkit = process.env.WEBKIT_PATH ? {executablePath: process.env.WEBKIT_PATH} : {};

module.exports = defineConfig({
  testDir: '.', timeout: 90_000, fullyParallel: true,
  // a cena 3D é desenhada pelo processador: com um navegador por núcleo, sobra pouco para o app e para o banco
  workers: Number(process.env.WORKERS) || 2, reporter: 'list',
  use: {baseURL: process.env.BASE_URL || 'http://localhost:8080', locale: 'pt-BR'},
  projects: ['chromium', 'webkit'].flatMap(browserName => Object.entries(TAMANHOS).map(([nome, [width, height]]) => ({
    name: `${browserName}-${nome}`,
    use: {
      browserName, viewport: {width, height}, hasTouch: width !== 1366,
      launchOptions: browserName === 'chromium' ? {args: ['--no-proxy-server', ...placa]} : webkit
    }
  })))
});
