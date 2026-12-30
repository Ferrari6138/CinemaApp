package com.cinemaapp;

import com.cinemaapp.models.Cinema;
import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.CinemaRepository;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.repository.UsuarioRepository;
import com.cinemaapp.service.CinemaManagerService;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.SessaoService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@WithMockUser(username = "admin@cinema.com", roles = "ADMIN")
class AdminTests {

    private static final LocalDateTime BASE = LocalDateTime.now().plusDays(40).withHour(14).withMinute(0).withSecond(0).withNano(0);

    @Autowired private MockMvc mvc;
    @Autowired private FilmeRepository filmeRepository;
    @Autowired private SessaoRepository sessaoRepository;
    @Autowired private CinemaRepository cinemaRepository;
    @Autowired private ReservaRepository reservaRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private ReservaService reservaService;
    @Autowired private SessaoService sessaoService;
    @Autowired private CinemaManagerService gestor;
    @Autowired private PasswordEncoder passwordEncoder;

    private Filme novoFilme(int duracao) {
        Filme f = new Filme();
        f.setTitulo("Filme de teste");
        f.setDuracao(duracao);
        f.setClassificacao("14");
        f.setPreco(new BigDecimal("20.00"));
        return filmeRepository.save(f);
    }

    private Cinema novoCinema() {
        return cinemaRepository.save(new Cinema("Cinema " + UUID.randomUUID(), null));
    }

    private Sessao novaSessao(Filme filme, Cinema cinema, LocalDateTime quando) {
        Sessao s = new Sessao();
        s.setFilme(filme);
        s.setCinema(cinema);
        s.setDataHora(quando);
        s.setSala("Sala 1");
        return sessaoRepository.save(s);
    }

    private Usuario novoUsuario() {
        return usuarioRepository.save(new Usuario("Pessoa Teste", UUID.randomUUID() + "@example.com",
                passwordEncoder.encode("Senha123")));
    }

    // ---------- classificação ----------

    @Test
    void editarFilmeMantemAClassificacao() throws Exception {
        Filme filme = novoFilme(100);

        mvc.perform(get("/filmes/editar/" + filme.getId()).with(csrf()))
                .andExpect(content().string(containsString("<option value=\"14\" selected=\"selected\">14 anos</option>")));
        mvc.perform(multipart("/filmes/editar/" + filme.getId()).file("file", new byte[0]).with(csrf())
                        .param("titulo", "Novo título").param("classificacao", "14").param("preco", "20,00"))
                .andExpect(redirectedUrl("/filmes/" + filme.getId()));

        Filme salvo = filmeRepository.findById(filme.getId()).orElseThrow();
        assertThat(salvo.getTitulo()).isEqualTo("Novo título");
        assertThat(salvo.getClassificacao()).isEqualTo("14");
    }

    @ParameterizedTest
    @CsvSource({"14+,14", "Livre,L", "L,L", "18,18", "'',"})
    void classificacoesAntigasSaoConvertidas(String antiga, String esperada) {
        Filme filme = new Filme();
        filme.setClassificacao(antiga);
        assertThat(filme.getClassificacao()).isEqualTo(esperada);
    }

    // ---------- exclusão ----------

    @Test
    void naoExcluiFilmeNemSessaoComReservaConfirmada() throws Exception {
        Filme filme = novoFilme(100);
        Sessao sessao = novaSessao(filme, novoCinema(), BASE);
        Reserva reserva = reservaService.criarReserva(sessao.getId(), "A1", "cliente@cinema.com");

        for (String url : new String[]{"/filmes/" + filme.getId(), "/sessoes/" + sessao.getId()}) {
            mvc.perform(post(url + "/deletar").with(csrf()))
                    .andExpect(redirectedUrl("/filmes/" + filme.getId()))
                    .andExpect(flash().attribute("error", containsString("1 reserva(s) confirmada(s)")));
        }
        assertThat(reservaRepository.existsById(reserva.getId())).isTrue();

        reservaService.cancelarReserva(reserva.getId());
        mvc.perform(post("/sessoes/" + sessao.getId() + "/deletar").with(csrf()))
                .andExpect(flash().attributeExists("success"));
        mvc.perform(post("/filmes/" + filme.getId() + "/deletar").with(csrf()))
                .andExpect(redirectedUrl("/filmes"));
        assertThat(filmeRepository.existsById(filme.getId())).isFalse();
    }

    // ---------- conflito de sala ----------

    private ResultActions criarSessao(Filme filme, Cinema cinema, LocalDateTime quando) throws Exception {
        return mvc.perform(post("/sessoes/nova/" + filme.getId()).with(csrf())
                .param("cinemaId", cinema.getId().toString()).param("dataHora", quando.toString())
                .param("sala", "Sala 1").param("capacidade", "70"));
    }

    @Test
    void recusaSessaoQueSobrepoeOutraNaMesmaSala() throws Exception {
        Filme filme = novoFilme(120);
        Cinema cinema = novoCinema();
        Sessao existente = novaSessao(filme, cinema, BASE);

        for (int minutos : new int[]{0, 119, -119}) {
            criarSessao(filme, cinema, BASE.plusMinutes(minutos))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("já está ocupada")))
                    .andExpect(content().string(containsString("value=\"70\"")));
        }
        criarSessao(filme, cinema, BASE.plusMinutes(120)).andExpect(redirectedUrl("/filmes/" + filme.getId()));
        criarSessao(filme, cinema, BASE.minusMinutes(120)).andExpect(redirectedUrl("/filmes/" + filme.getId()));
        criarSessao(filme, novoCinema(), BASE).andExpect(redirectedUrl("/filmes/" + filme.getId()));

        // salvar a própria sessão sem mudar o horário não é conflito
        mvc.perform(post("/sessoes/editar/" + existente.getId()).with(csrf())
                        .param("cinemaId", cinema.getId().toString()).param("dataHora", BASE.toString())
                        .param("sala", "Sala 1").param("capacidade", "90"))
                .andExpect(redirectedUrl("/filmes/" + filme.getId()));
        assertThat(sessaoRepository.findById(existente.getId()).orElseThrow().getCapacidade()).isEqualTo(90);
    }

    @Test
    void sessoesIniciaisEDoGestorNaoSeSobrepoem() {
        novoFilme(200); // mais longo que o intervalo de 3 horas entre os horários do gestor
        novoFilme(200);
        gestor.gerarSessoesFuturas();

        for (Sessao s : sessaoRepository.findAllAtivas()) {
            Sessao completa = sessaoRepository.findByIdWithFilme(s.getId()).orElseThrow();
            if (completa.getCinema() == null) continue;
            assertThat(sessaoService.buscarConflito(completa)).as("conflito da sessão " + s.getId()).isEmpty();
        }
    }

    // ---------- usuários ----------

    @Test
    void listaEBuscaUsuarios() throws Exception {
        Usuario u = novoUsuario();
        mvc.perform(get("/admin/usuarios").with(csrf()).param("busca", u.getEmail().toUpperCase()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(u.getEmail())))
                .andExpect(content().string(not(containsString("cliente@cinema.com"))));
    }

    @Test
    void promoveERebaixaUsuario() throws Exception {
        Usuario u = novoUsuario();
        for (String valor : new String[]{"true", "false"}) {
            mvc.perform(post("/admin/usuarios/" + u.getId() + "/admin").with(csrf()).param("valor", valor))
                    .andExpect(flash().attributeExists("success"));
            assertThat(usuarioRepository.findById(u.getId()).orElseThrow().getRole())
                    .isEqualTo(valor.equals("true") ? "ADMIN" : "USER");
        }
    }

    @Test
    void adminNaoAlteraAPropriaConta() throws Exception {
        Long id = usuarioRepository.findByEmail("admin@cinema.com").orElseThrow().getId();
        mvc.perform(post("/admin/usuarios/" + id + "/admin").with(csrf()).param("valor", "false"))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(post("/admin/usuarios/" + id + "/bloqueio").with(csrf()).param("valor", "true"))
                .andExpect(flash().attributeExists("error"));
        Usuario admin = usuarioRepository.findById(id).orElseThrow();
        assertThat(admin.getRole()).isEqualTo("ADMIN");
        assertThat(admin.isBloqueado()).isFalse();
    }

    @Test
    @WithMockUser(username = "cliente@cinema.com")
    void clienteNaoAcessaGestaoDeUsuarios() throws Exception {
        mvc.perform(get("/admin/usuarios")).andExpect(status().isForbidden());
        mvc.perform(post("/admin/usuarios/1/admin").with(csrf()).param("valor", "true")).andExpect(status().isForbidden());
    }
}
