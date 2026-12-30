# CinemaApp

Um cinema de rua brasileiro que funciona no navegador. Você para na calçada, escolhe o filme no letreiro, entra na sala em 3D, senta na poltrona para ver a tela dali e só então compra o ingresso.

![Fachada do cinema em 3D, com letreiro e cartazes](docs/fachada.jpg)

**[Abrir a demonstração](https://claude.ai/artifact/XUcnhJGQm2PPSNecHcjcLi)** · roda inteira no navegador, com dados de exemplo.

## O que dá para fazer

**Quem vai ao cinema**

- Ver a programação por dia, gênero e nome, sem precisar de conta
- Sentar virtualmente em qualquer poltrona e ver a tela daquele lugar, com a distância em metros
- Pedir os melhores lugares juntos para o grupo
- Escolher a poltrona antes de entrar na conta, sem perder a escolha
- Pagar com um Pix de teste, com dez minutos de poltrona guardada
- Receber o ingresso com QR Code, imprimir ou pôr na agenda

**Quem trabalha no cinema**

- Acompanhar ocupação, receita e reservas por dia
- Conferir ingressos pela câmera do celular e impedir que o mesmo ingresso entre duas vezes
- Cuidar de filmes, sessões, cinemas e usuários
- Importar filmes do TMDB com a classificação indicativa brasileira e completar a programação sozinho

![Vista da tela a partir da poltrona escolhida](docs/sala.jpg)

![Painel do administrador](docs/cabine.jpg)

![Programação, sala e ingresso no celular](docs/celular.jpg)

## Decisões técnicas

| Problema | Solução |
|---|---|
| Duas pessoas compram a mesma poltrona ao mesmo tempo | A sessão é travada no banco durante a reserva. Um teste dispara compras simultâneas e confere que só uma vence. |
| Reserva que ninguém paga | Expira em dez minutos e libera a poltrona, sem depender de tarefa agendada para isso. |
| Roubo ou adivinhação de conta | BCrypt, CSRF em todos os formulários, espera após cinco senhas erradas, e trocar a senha encerra os outros logins. |
| Código malicioso na página | Content Security Policy sem nenhum código embutido. Um teste varre todas as telas. |
| Arquivo perigoso disfarçado de foto | Toda imagem é aberta e regravada como JPEG com nome sorteado, o que também apaga a localização da foto. |
| Privacidade (LGPD) | Sem rastreadores. A pessoa baixa os próprios dados e exclui a conta, e as vendas ficam anônimas. |
| 3D para todo mundo | O mapa comum da sala funciona por teclado e leitor de tela. O 3D respeita a preferência por menos movimento e tem botão de pausa. |

## Tecnologias

Java 21, Spring Boot 3.4 (MVC, Security, Session JDBC, Data JPA), PostgreSQL, Thymeleaf, Three.js, ZXing, JUnit 5 e GitHub Actions.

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
| `TMDB_API_KEY` | Importação de filmes do TMDB (opcional) |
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
└── src/test/                      testes
```

## Créditos

Este produto usa a API do TMDB, mas não é endossado nem certificado pelo TMDB. Three.js tem licença MIT; as fontes Big Shoulders e Instrument Sans têm licença OFL. Os textos das licenças estão em `static/licencas`. O Pix é de teste e nenhum valor é cobrado.
