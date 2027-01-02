# CinemaApp

Um cinema de rua brasileiro que funciona no navegador. Você para na calçada, escolhe o filme no letreiro, entra na sala em 3D, senta na poltrona para ver a tela dali e só então compra o ingresso.

![Fachada do cinema em 3D, com letreiro e cartazes](docs/fachada.jpg)

**[Abrir a demonstração](https://claude.ai/artifact/XUcnhJGQm2PPSNecHcjcLi)** · roda inteira no navegador, com dados de exemplo.

## O que dá para fazer

**Quem vai ao cinema**

- Ver a programação por dia, gênero e nome, sem precisar de conta
- Sentar virtualmente em qualquer poltrona e ver a tela daquele lugar, com a distância em metros
- Viver a sessão em tela cheia: a cortina fecha, as luzes baixam, a contagem aparece e o filme começa, com som
- **Ir junto:** mandar um link para os amigos e escolher as poltronas na mesma sala em 3D, ao vivo, cada um no seu aparelho. Quando alguém começa a sessão, os outros entram no mesmo instante do filme
- **Ouvir daqui:** escutar com fones como o som chega em cada poltrona, com direção, distância e eco, e ler o resultado em texto
- **Fachada viva:** ver o céu na hora do cinema e, na calçada, uma pessoa na fila para cada ingresso das próximas horas, até 14
- Pedir os melhores lugares juntos para o grupo ou pintar a sala pela qualidade da vista
- Saber se a sessão é dublada, legendada ou com áudio original
- Reservar lugar de cadeirante e acompanhante, com símbolo e nome no mapa e no 3D
- Ver as próximas estreias no Brasil, buscadas todo dia no TMDB
- Escolher a poltrona antes de entrar na conta, sem perder a escolha
- Pagar com um Pix de teste, com dez minutos de poltrona guardada
- Receber o ingresso com QR Code, imprimir ou pôr na agenda
- Abrir o ingresso mesmo sem internet na porta do cinema
- Dar nota ao filme depois da sessão, só para quem usou o ingresso

**Quem trabalha no cinema**

- Acompanhar ocupação, receita e reservas por dia
- Conferir ingressos pela câmera do celular e impedir que o mesmo ingresso entre duas vezes
- Ver relatórios por período, com ocupação e comparecimento, e baixar a planilha
- Pausar e reabrir as vendas de uma sessão sem perder quem já comprou
- Buscar qualquer reserva por pessoa, filme, código ou situação
- Cuidar de filmes, gêneros, sessões, cinemas, usuários e dos lugares acessíveis de cada sala
- Importar filmes do TMDB com a classificação indicativa brasileira e completar a programação sozinho

![Sala de cinema com a cortina fechada antes da sessão](docs/sessao.jpg)

![A contagem do filme vista da poltrona](docs/sala.jpg)

![Três amigos escolhendo poltronas juntos, com o nome de cada um sobre o lugar](docs/junto.jpg)

![A mesma fachada à noite, com a fila na calçada](docs/noite.jpg)

![Painel do administrador](docs/cabine.jpg)

![Programação, sala e ingresso no celular](docs/celular.jpg)

## Decisões técnicas

| Problema | Solução |
|---|---|
| Duas pessoas compram a mesma poltrona ao mesmo tempo | A sessão é travada no banco durante a reserva. Um teste dispara compras simultâneas e confere que só uma vence. |
| Reserva que ninguém paga | Expira em dez minutos e libera a poltrona, sem depender de tarefa agendada para isso. |
| Amigos escolhendo poltronas ao mesmo tempo | O grupo vive só na memória do servidor, sem conta e sem gravar apelidos. O convite é um código sorteado que fica depois do `#` no link, fora dos registros do servidor. Combinar não reserva: a venda continua passando pela trava da sessão. |
| Som de cada lugar | A Web Audio API posiciona cada caixa da sala em volta de quem ouve, com o atraso e a perda da distância. Nenhuma gravação é baixada. |
| Roubo ou adivinhação de conta | BCrypt, CSRF em todos os formulários, espera após cinco senhas erradas, e trocar a senha encerra os outros logins. |
| Código malicioso na página | Content Security Policy sem nenhum código embutido. Um teste varre todas as telas. |
| Arquivo perigoso disfarçado de foto | Toda imagem é aberta e regravada como JPEG com nome sorteado, o que também apaga a localização da foto. |
| Privacidade (LGPD) | Sem rastreadores. A pessoa baixa os próprios dados e exclui a conta, e as vendas ficam anônimas. |
| Celular fraco ou sem 3D | A cena perde resolução e materiais aos poucos para manter a fluidez. Sem WebGL, ou se a placa de vídeo cair, um desenho plano da mesma sala assume sem perder a escolha. |
| Sinal fraco na porta do cinema | Um service worker guarda só os ingressos abertos. A rede vem sempre primeiro, e sair da conta apaga as cópias. |
| Título de filme que vira fórmula no Excel | A planilha neutraliza textos que começam com `=`, `+`, `-` ou `@`. |
| Realismo sem pesar | Tecido, madeira, carpete, céu e som são criados por código no próprio aparelho, sem baixar fotos nem gravações. Cada cena fica abaixo de 80 mil triângulos por quadro, e um teste confere a sala. |
| Mudar o banco sem perder dados | Migrações com Flyway, que também adotam bancos criados antes dele. O Hibernate só confere o esquema. |
| Lugar acessível para quem precisa | A pessoa confirma que o grupo precisa do lugar, e o servidor recusa a reserva sem isso. A confirmação não é guardada. |
| 3D para todo mundo | O mapa comum da sala funciona por teclado e leitor de tela. O 3D respeita a preferência por menos movimento e tem botão de pausa. |

## Tecnologias

Java 21, Spring Boot 3.4 (MVC, Security, Session JDBC, Data JPA), PostgreSQL, Flyway, Thymeleaf, Three.js, ZXing, JUnit 5, Playwright e GitHub Actions.

## Rodar no seu computador

Você precisa de Java 21, Maven 3.9 e PostgreSQL.

```bash
git clone https://github.com/Ferrari6138/CinemaApp.git
cd CinemaApp/Backend

export DB_URL=jdbc:postgresql://localhost:5432/cinema
export DB_USERNAME=postgres
export DB_PASSWORD=sua-senha
export MAIL_USER=seu-email MAIL_PASSWORD=senha-de-app   # só para recuperar senha

mvn spring-boot:run
```

Abra `http://localhost:8080`. Com o banco vazio, o app cria filmes, sessões e duas contas:

| Perfil | Email | Senha |
|---|---|---|
| Administrador | `admin@cinema.com` | `Admin123` |
| Cliente | `cliente@cinema.com` | `Cliente123` |

Em um site aberto, defina `SENHA_ADMIN` e `SENHA_CLIENTE` antes da primeira execução.

### Testes

```bash
mvn test   # usa um banco em memória, sem configurar nada
```

Os testes de tela abrem o app em 12 tamanhos, do celular de 320 px ao computador, no Chromium e no WebKit, e fazem a compra completa com e sem WebGL. Com o app rodando e o banco recém-criado:

```bash
cd Backend/e2e && npm ci && npx playwright install && npx playwright test
```

### Banco de dados

O esquema fica em `Backend/src/main/resources/db/migration`. Para mudá-lo, crie o próximo arquivo (`V8__descricao.sql`) e nunca edite um que já foi publicado.

### Cenas em 3D

O código fica em `Backend/frontend/src`. O arquivo pronto já está no repositório; para gerar de novo:

```bash
cd Backend/frontend && npm ci && npm run build
```

## Variáveis de ambiente

| Variável | Para que serve |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Banco PostgreSQL (obrigatórias) |
| `MAIL_USER`, `MAIL_PASSWORD` | Gmail que envia a recuperação de senha (obrigatórias, mesmo com valores de teste) |
| `APP_BASE_URL` | Endereço público do site, usado no link do email |
| `COOKIE_SECURE` | `true` quando o site usa HTTPS |
| `SENHA_ADMIN`, `SENHA_CLIENTE` | Senhas das contas iniciais |
| `TMDB_API_KEY` | Filmes em cartaz e próximas estreias do TMDB (opcional) |
| `UPLOAD_DIR` | Pasta das imagens enviadas |
| `APP_FUSO` | Fuso horário do cinema (padrão `America/Sao_Paulo`) |
| `RESERVA_MINUTOS_PARA_PAGAR` | Tempo de poltrona guardada (padrão 10) |
| `PORT` | Porta do servidor (padrão 8080) |

## Estrutura

```
Backend/
├── frontend/src/                  cenas em 3D (fachada e sala)
├── src/main/java/com/cinemaapp/   config, controllers, models, repository, security, service
├── src/main/resources/templates/  telas
├── src/main/resources/static/     estilo, fontes, código do navegador e licenças
├── src/main/resources/db/migration/  mudanças do banco
├── src/test/                      testes
└── e2e/                           testes de tela em celular, tablet e computador
```

## Créditos

Este produto usa a API do TMDB, mas não é endossado nem certificado pelo TMDB. Three.js tem licença MIT; as fontes Big Shoulders e Instrument Sans têm licença OFL. Os textos das licenças estão em `static/licencas`. O Pix é de teste e nenhum valor é cobrado.
