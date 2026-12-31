package com.cinemaapp;

import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.repository.UsuarioRepository;
import com.cinemaapp.service.ReservaService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Acesso, privacidade e proteção da conta. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SegurancaTests {

    private static final Path UPLOADS = Path.of("target/uploads-teste");

    @Autowired private MockMvc mvc;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private ReservaRepository reservaRepository;
    @Autowired private FilmeRepository filmeRepository;
    @Autowired private SessaoRepository sessaoRepository;
    @Autowired private ReservaService reservaService;
    @Autowired private PasswordEncoder passwordEncoder;

    private Filme filme;
    private Sessao sessao;

    @BeforeEach
    void cenario() {
        filme = new Filme();
        filme.setTitulo("Filme da segurança");
        filme.setPreco(new BigDecimal("20.00"));
        filme.setEmCartaz(true);
        filme = filmeRepository.save(filme);
        sessao = new Sessao();
        sessao.setFilme(filme);
        sessao.setDataHora(LocalDateTime.now().plusDays(1));
        sessao.setSala("Sala 1");
        sessao = sessaoRepository.save(sessao);
    }

    private Usuario novoUsuario() {
        return usuarioRepository.save(new Usuario("Pessoa Teste", UUID.randomUUID() + "@example.com",
                passwordEncoder.encode("Antiga123")));
    }

    private ResultActions entrar(String email, String senha) throws Exception {
        return mvc.perform(post("/auth/login").with(csrf()).param("username", email).param("password", senha));
    }

    private Cookie login(Usuario u) throws Exception {
        return entrar(u.getEmail(), "Antiga123").andReturn().getResponse().getCookie("CINEMA_SESSION");
    }

    // ---------- acesso ----------

    @Test
    void visitanteVeProgramacaoESalaMasPrecisaEntrarParaComprar() throws Exception {
        mvc.perform(get("/filmes")).andExpect(status().isOk());
        mvc.perform(get("/filmes/" + filme.getId())).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Administração do filme"))));
        mvc.perform(get("/reservas/sessao/" + sessao.getId())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Entrar e continuar")));
        mvc.perform(get("/privacidade")).andExpect(status().isOk());

        mvc.perform(post("/reservas/nova").with(csrf()).param("sessaoId", sessao.getId().toString()).param("assentos", "A1"))
                .andExpect(redirectedUrlPattern("**/auth/login"));
        mvc.perform(get("/admin/dashboard")).andExpect(redirectedUrlPattern("**/auth/login"));
        mvc.perform(get("/reservas/minhas")).andExpect(redirectedUrlPattern("**/auth/login"));
    }

    @Test
    void poltronasEscolhidasContinuamDepoisDoLogin() throws Exception {
        Usuario u = novoUsuario();
        String continuar = "/reservas/sessao/" + sessao.getId() + "/continuar?assentos=C4,C5";
        Cookie visita = mvc.perform(get(continuar)).andExpect(redirectedUrlPattern("**/auth/login"))
                .andReturn().getResponse().getCookie("CINEMA_SESSION");

        var resposta = mvc.perform(post("/auth/login").with(csrf()).cookie(visita)
                .param("username", u.getEmail()).param("password", "Antiga123")).andReturn().getResponse();
        assertThat(resposta.getRedirectedUrl()).contains("/continuar?assentos=C4,C5");

        Cookie dentro = resposta.getCookie("CINEMA_SESSION");
        String mapa = mvc.perform(get(continuar).cookie(dentro)).andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
        mvc.perform(get(URI.create(mapa)).cookie(dentro))
                .andExpect(status().isOk()).andExpect(content().string(containsString("value=\"C4,C5\"")));
    }

    @Test
    void filmeForaDeCartazSoApareceParaAdministradores() throws Exception {
        filme.setEmCartaz(false);
        filmeRepository.save(filme);
        mvc.perform(get("/filmes/" + filme.getId())).andExpect(status().is3xxRedirection());
        Usuario u = novoUsuario();
        u.setRole("ADMIN");
        usuarioRepository.save(u);
        mvc.perform(get("/filmes/" + filme.getId()).cookie(login(u))).andExpect(status().isOk());
    }

    @Test
    void loginSemTokenDeSegurancaERecusado() throws Exception {
        Usuario u = novoUsuario();
        mvc.perform(post("/auth/login").param("username", u.getEmail()).param("password", "Antiga123"))
                .andExpect(status().isForbidden());
    }

    @Test
    void cincoSenhasErradasSeguramNovasTentativasSoDaquelaConta() throws Exception {
        Usuario alvo = novoUsuario();
        for (int i = 0; i < 5; i++) {
            entrar(alvo.getEmail(), "Errada123").andExpect(redirectedUrl("/auth/login?error=true"));
        }
        entrar(alvo.getEmail().toUpperCase(), "Antiga123").andExpect(redirectedUrl("/auth/login?espera=true"));
        entrar(novoUsuario().getEmail(), "Antiga123").andExpect(redirectedUrl("/filmes"));
    }

    @Test
    void trocarASenhaDerrubaOsOutrosAparelhos() throws Exception {
        Usuario u = novoUsuario();
        Cookie celular = login(u);
        Cookie computador = login(u);
        mvc.perform(post("/usuarios/configuracoes/senha").with(csrf()).cookie(computador)
                .param("senhaAtual", "Antiga123").param("novaSenha", "Nova1234").param("confirmaSenha", "Nova1234"))
                .andExpect(redirectedUrl("/usuarios/perfil"));
        mvc.perform(get("/usuarios/perfil").cookie(computador)).andExpect(status().isOk());
        mvc.perform(get("/usuarios/perfil").cookie(celular)).andExpect(status().is3xxRedirection());
    }

    // ---------- navegador ----------

    @Test
    void paginasSoAceitamCodigoDoProprioSite() throws Exception {
        mvc.perform(get("/filmes")).andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", not(containsString("unsafe"))))
                .andExpect(header().string("Referrer-Policy", "same-origin"));

        for (Resource r : new PathMatchingResourcePatternResolver().getResources("classpath:/templates/**/*.html")) {
            String html = r.getContentAsString(StandardCharsets.UTF_8);
            assertThat(html).as("código embutido em %s", r.getFilename())
                    .doesNotContainPattern("\\son[a-z]+=|\\sstyle=|<style|<script(?![^>]*src=)|(src|stylesheet\" href)=\"https?:");
        }
    }

    // ---------- imagens ----------

    private static byte[] jpeg(int largura, int altura) throws Exception {
        BufferedImage img = new BufferedImage(largura, altura, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, largura / 2, altura);
        g.dispose();
        ByteArrayOutputStream saida = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", saida);
        return saida.toByteArray();
    }

    /** Põe um bloco EXIF com a orientação 6 (foto de celular em pé) logo depois do início do JPEG. */
    private static byte[] deitada(byte[] jpeg) {
        byte[] exif = {(byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8,
                0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.write(jpeg, 0, 2);
        s.writeBytes(exif);
        s.write(jpeg, 2, jpeg.length - 2);
        return s.toByteArray();
    }

    private ResultActions enviarFoto(Cookie login, String nome, byte[] conteudo) throws Exception {
        return mvc.perform(multipart("/usuarios/configuracoes/avatar")
                .file(new MockMultipartFile("avatar", nome, "image/jpeg", conteudo)).with(csrf()).cookie(login));
    }

    @Test
    void paginaDisfarcadaDeFotoERecusada() throws Exception {
        Usuario u = novoUsuario();
        enviarFoto(login(u), "../../foto.html", "<script>alert(1)</script>".getBytes())
                .andExpect(flash().attributeExists("error"));
        assertThat(usuarioRepository.findById(u.getId()).orElseThrow().getAvatar()).isNull();
    }

    @Test
    void fotoERegravadaSemOsDadosDoAparelhoEDePe() throws Exception {
        Usuario u = novoUsuario();
        enviarFoto(login(u), "../../foto.html", deitada(jpeg(80, 40))).andExpect(flash().attributeExists("success"));

        String nome = usuarioRepository.findById(u.getId()).orElseThrow().getAvatar();
        assertThat(nome).matches("[0-9a-f-]{36}\\.jpg");
        byte[] gravada = Files.readAllBytes(UPLOADS.resolve(nome));
        assertThat(new String(gravada, StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
        BufferedImage img = ImageIO.read(UPLOADS.resolve(nome).toFile());
        assertThat(img.getWidth()).isEqualTo(40);
        assertThat(img.getHeight()).isEqualTo(80);
        assertThat(new Color(img.getRGB(20, 10)).getRed()).isGreaterThan(200); // a esquerda virou o topo
        assertThat(new Color(img.getRGB(20, 70)).getRed()).isLessThan(60);
    }

    // ---------- dados da pessoa ----------

    @Test
    void pessoaBaixaOsPropriosDadosSemASenha() throws Exception {
        Usuario u = novoUsuario();
        reservaService.criarReserva(sessao.getId(), "B1", u.getEmail());
        mvc.perform(get("/usuarios/meus-dados").cookie(login(u)))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(jsonPath("$.email").value(u.getEmail()))
                .andExpect(jsonPath("$.reservas[0].filme").value("Filme da segurança"))
                .andExpect(content().string(not(containsString("$2a$"))));
    }

    @Test
    void excluirAContaApagaAIdentidadeECancelaSessoesFuturas() throws Exception {
        Usuario u = novoUsuario();
        Reserva r = reservaService.criarReserva(sessao.getId(), "B2", u.getEmail());
        reservaService.confirmarPagamento(r.getId());
        Cookie login = login(u);

        mvc.perform(post("/usuarios/excluir-conta").with(csrf()).cookie(login).param("senha", "Errada123"))
                .andExpect(redirectedUrl("/usuarios/configuracoes"));
        assertThat(usuarioRepository.findByEmail(u.getEmail())).isPresent();

        mvc.perform(post("/usuarios/excluir-conta").with(csrf()).cookie(login).param("senha", "Antiga123"))
                .andExpect(redirectedUrl("/auth/login?contaExcluida=true"));
        assertThat(usuarioRepository.findByEmail(u.getEmail())).isEmpty();
        assertThat(usuarioRepository.findById(u.getId()).orElseThrow().getNome()).isEqualTo("Conta excluída");
        assertThat(reservaRepository.findById(r.getId()).orElseThrow().getStatus()).isEqualTo("CANCELADA");
        mvc.perform(get("/usuarios/perfil").cookie(login)).andExpect(status().is3xxRedirection());
        entrar(u.getEmail(), "Antiga123").andExpect(redirectedUrl("/auth/login?error=true"));
    }

    @Test
    void agendaDoIngressoSoSaiParaODono() throws Exception {
        Usuario dono = novoUsuario();
        Reserva r = reservaService.criarReserva(sessao.getId(), "B3", dono.getEmail());
        reservaService.confirmarPagamento(r.getId());
        String url = "/reservas/" + r.getId() + "/calendario.ics";
        mvc.perform(get(url).cookie(login(dono))).andExpect(status().isOk())
                .andExpect(content().string(containsString("BEGIN:VEVENT")));
        assertThat(mvc.perform(get(url).cookie(login(novoUsuario()))).andReturn().getResponse().getContentAsString())
                .doesNotContain("BEGIN:VEVENT");
    }

    // ---------- telas ----------

    @ParameterizedTest
    @ValueSource(strings = {"/admin/dashboard", "/admin/filmes", "/admin/cinemas", "/admin/cinemas/novo", "/admin/usuarios",
            "/admin/reservas", "/admin/generos", "/admin/relatorios", "/filmes/novo", "/ingressos", "/usuarios/perfil", "/usuarios/configuracoes", "/reservas/minhas"})
    @WithMockUser(username = "admin@cinema.com", roles = "ADMIN")
    void telasAbremInteiras(String url) throws Exception {
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().string(containsString("</html>")))
                .andExpect(content().string(not(containsString("th:")))); // código do template que escapou para a tela
    }
}
