package com.cinemaapp;

import com.cinemaapp.models.Audio;
import com.cinemaapp.models.Cinema;
import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.CinemaRepository;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.service.LugaresAcessiveis;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.SessaoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Áudio das sessões e lugares para cadeirante e acompanhante. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessaoAcessivelTests {

    private static final String CLIENTE = "cliente@cinema.com", ADMIN = "admin@cinema.com";

    @Autowired private MockMvc mvc;
    @Autowired private ReservaService reservaService;
    @Autowired private SessaoService sessaoService;
    @Autowired private LugaresAcessiveis lugares;
    @Autowired private SessaoRepository sessaoRepository;
    @Autowired private FilmeRepository filmeRepository;
    @Autowired private CinemaRepository cinemaRepository;

    private Cinema cinema;
    private Filme filme;
    private Sessao sessao;

    @BeforeEach
    void novaSessao() {
        cinema = cinemaRepository.save(new Cinema("Cinema " + UUID.randomUUID(), "Rua A"));
        filme = new Filme();
        filme.setTitulo("Filme " + UUID.randomUUID());
        filme.setPreco(new BigDecimal("20.00"));
        filme = filmeRepository.save(filme);
        sessao = salvar("Sala 1", Audio.LEGENDADO);
    }

    private Sessao salvar(String sala, Audio audio) {
        Sessao s = new Sessao();
        s.setFilme(filme);
        s.setCinema(cinema);
        s.setSala(sala);
        s.setAudio(audio);
        s.setDataHora(LocalDateTime.now().plusDays(3));
        return sessaoRepository.save(s);
    }

    @Test
    void semDeclararAReservaDeLugarAcessivelERecusada() {
        for (String assentos : List.of("A5", "A4", "B1,A6")) {
            assertThatThrownBy(() -> reservaService.criarReserva(sessao.getId(), assentos, CLIENTE))
                    .hasMessageContaining("confirme que alguém do grupo precisa");
        }
        assertThat(sessaoService.getAssentosOcupados(sessao.getId())).isEmpty();

        assertThat(reservaService.criarReserva(sessao.getId(), "A5,A4", CLIENTE, true).getAssentos()).isEqualTo("A5,A4");
        assertThat(reservaService.criarReserva(sessao.getId(), "B1", ADMIN).getAssentos()).isEqualTo("B1");
    }

    @Test
    void lugarAcessivelDisputadoTemUmDonoSo() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            CountDownLatch largada = new CountDownLatch(1);
            List<Future<Reserva>> tentativas = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                String email = i % 2 == 0 ? CLIENTE : ADMIN;
                tentativas.add(pool.submit(() -> {
                    largada.await();
                    return reservaService.criarReserva(sessao.getId(), "A6", email, true);
                }));
            }
            largada.countDown();
            List<String> donos = new ArrayList<>();
            for (Future<Reserva> t : tentativas) {
                try {
                    donos.add(t.get().getUsuario().getEmail());
                } catch (ExecutionException e) {
                    assertThat(e.getCause()).hasMessageContaining("já está ocupado");
                }
            }
            assertThat(donos.stream().distinct()).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @WithMockUser(username = CLIENTE)
    void formularioSoReservaComAConfirmacaoMarcada() throws Exception {
        mvc.perform(post("/reservas/nova").with(csrf()).param("sessaoId", sessao.getId().toString()).param("assentos", "A5"))
                .andExpect(redirectedUrl("/reservas/sessao/" + sessao.getId()))
                .andExpect(flash().attribute("error", containsString("O lugar A5 é para cadeirante")));
        mvc.perform(post("/reservas/nova").with(csrf()).param("sessaoId", sessao.getId().toString()).param("assentos", "A5")
                        .param("acessivel", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attributeCount(0));
    }

    @Test
    void mapaIdentificaOsLugaresComSimboloETexto() throws Exception {
        mvc.perform(get("/reservas/sessao/" + sessao.getId()))
                .andExpect(content().string(containsString("aria-label=\"Lugar A5, para cadeirante\"")))
                .andExpect(content().string(containsString("aria-label=\"Lugar A7, para acompanhante\"")))
                .andExpect(content().string(containsString("href=\"#i-cadeirante\"")))
                .andExpect(content().string(containsString("Legendado")));
    }

    @Test
    @WithMockUser(roles = "ADMIN", username = ADMIN)
    void administracaoTrocaOsLugaresDeUmaSalaSo() throws Exception {
        String url = "/admin/cinemas/" + cinema.getId() + "/lugares";
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().string(containsString("A5, A6")));
        mvc.perform(post(url).with(csrf()).param("sala", "Sala 1").param("cadeirante", "b1, B2").param("acompanhante", "B3"))
                .andExpect(redirectedUrl(url)).andExpect(flash().attributeExists("success"));

        assertThat(lugares.daSessao(sessao)).isEqualTo(Map.of("B1", "cadeirante", "B2", "cadeirante", "B3", "acompanhante"));
        assertThat(lugares.daSessao(salvar("Sala 2", null))).containsKeys("A4", "A5", "A6", "A7");
        assertThat(reservaService.criarReserva(sessao.getId(), "A5", CLIENTE).getId()).isNotNull();

        for (String[] errado : new String[][]{{"Z9", ""}, {"C1", "C1"}}) {
            mvc.perform(post(url).with(csrf()).param("sala", "Sala 1").param("cadeirante", errado[0]).param("acompanhante", errado[1]))
                    .andExpect(flash().attributeExists("error"));
        }
        assertThat(lugares.daSessao(sessao)).containsKey("B1");
        mvc.perform(post(url).with(csrf()).param("sala", "Sala inventada").param("cadeirante", "A1").param("acompanhante", ""))
                .andExpect(flash().attributeExists("error"));
    }

    @Test
    @WithMockUser(username = CLIENTE)
    void soAAdministracaoMudaOsLugares() throws Exception {
        mvc.perform(post("/admin/cinemas/" + cinema.getId() + "/lugares").with(csrf()).param("sala", "Sala 1")
                .param("cadeirante", "").param("acompanhante", "")).andExpect(status().isForbidden());
    }

    @Test
    void programacaoECompraMostramOAudio() throws Exception {
        mvc.perform(get("/filmes").param("q", filme.getTitulo())).andExpect(content().string(containsString("<em>Legendado</em>")));
        Sessao antiga = salvar("Sala 3", null);
        mvc.perform(get("/reservas/sessao/" + antiga.getId())).andExpect(content().string(containsString("Áudio não informado")));
    }

    @Test
    @WithMockUser(roles = "ADMIN", username = ADMIN)
    void administracaoEscolheOAudioDaSessao() throws Exception {
        mvc.perform(get("/sessoes/editar/" + sessao.getId())).andExpect(content().string(containsString("Áudio original")));
        mvc.perform(post("/sessoes/editar/" + sessao.getId()).with(csrf()).param("cinemaId", cinema.getId().toString())
                        .param("dataHora", LocalDateTime.now().plusDays(5).withSecond(0).withNano(0).toString().substring(0, 16))
                        .param("sala", "Sala 1").param("capacidade", "100").param("audio", "ORIGINAL"))
                .andExpect(status().is3xxRedirection());
        assertThat(sessaoRepository.findById(sessao.getId()).orElseThrow().getAudio()).isEqualTo(Audio.ORIGINAL);
        mvc.perform(get("/reservas/sessao/" + sessao.getId()))
                .andExpect(content().string(containsString("Áudio original"))).andExpect(content().string(not(containsString("Legendado"))));
    }
}
