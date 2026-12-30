package com.cinemaapp;

import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.SessaoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReservaTests {

    private static final String CLIENTE = "cliente@cinema.com";
    private static final String ADMIN = "admin@cinema.com";

    @Autowired private ReservaService reservaService;
    @Autowired private SessaoService sessaoService;
    @Autowired private SessaoRepository sessaoRepository;
    @Autowired private ReservaRepository reservaRepository;
    @Autowired private FilmeRepository filmeRepository;
    @Autowired private MockMvc mvc;

    private Sessao sessao;

    @BeforeEach
    void novaSessao() {
        sessao = salvarSessao(LocalDateTime.now().plusDays(1), 80, true);
    }

    private Sessao salvarSessao(LocalDateTime dataHora, int capacidade, boolean ativa) {
        Sessao s = new Sessao();
        s.setFilme(filmeRepository.findAll().get(0));
        s.setDataHora(dataHora);
        s.setSala("Sala de teste");
        s.setCapacidade(capacidade);
        s.setAtiva(ativa);
        return sessaoRepository.save(s);
    }

    @Test
    void reservaAssentosLivres() {
        Reserva reserva = reservaService.criarReserva(sessao.getId(), "A1, H10", CLIENTE);

        assertThat(reserva.getAssentos()).isEqualTo("A1,H10");
        assertThat(reserva.getQuantidade()).isEqualTo(2);
        assertThat(sessaoService.getAssentosDisponiveis(sessao.getId())).isEqualTo(78);
    }

    // I1 existe no mapa de 100 lugares, mas não nesta sala de 80
    @ParameterizedTest
    @ValueSource(strings = {"ZZ999", "A0", "A11", "I1", "", "A1,", "A1,A1"})
    void recusaSelecaoInvalida(String assentos) {
        assertThatThrownBy(() -> reservaService.criarReserva(sessao.getId(), assentos, CLIENTE))
                .isInstanceOf(RuntimeException.class);
        assertThat(sessaoService.getAssentosOcupados(sessao.getId())).isEmpty();
    }

    @Test
    void recusaSessaoPassadaOuDesativada() {
        Sessao passada = salvarSessao(LocalDateTime.now().minusHours(1), 100, true);
        Sessao desativada = salvarSessao(LocalDateTime.now().plusDays(1), 100, false);

        for (Sessao s : List.of(passada, desativada)) {
            assertThatThrownBy(() -> reservaService.criarReserva(s.getId(), "A1", CLIENTE))
                    .hasMessageContaining("não está mais disponível");
        }
    }

    @Test
    void assentoCanceladoVoltaAFicarLivre() {
        Reserva reserva = reservaService.criarReserva(sessao.getId(), "B1", CLIENTE);
        assertThatThrownBy(() -> reservaService.criarReserva(sessao.getId(), "B1", ADMIN))
                .hasMessageContaining("já está ocupado");

        reservaService.cancelarReserva(reserva.getId());

        assertThat(reservaService.criarReserva(sessao.getId(), "B1", ADMIN).getId()).isNotNull();
    }

    @Test
    void reservasSimultaneasNaoVendemOMesmoAssento() throws Exception {
        int pessoas = 6;
        ExecutorService pool = Executors.newFixedThreadPool(pessoas);
        try {
            for (int rodada = 1; rodada <= 10; rodada++) {
                String assento = "C" + rodada;
                CountDownLatch largada = new CountDownLatch(1);
                List<Future<Reserva>> tentativas = new ArrayList<>();
                for (int i = 0; i < pessoas; i++) {
                    String email = i % 2 == 0 ? CLIENTE : ADMIN;
                    tentativas.add(pool.submit(() -> {
                        largada.await();
                        return reservaService.criarReserva(sessao.getId(), assento, email);
                    }));
                }
                largada.countDown();

                // quem tenta de novo substitui a própria reserva não paga, então a mesma
                // pessoa pode ter mais de um sucesso, mas o assento só pode ter um dono
                Set<String> donos = new HashSet<>();
                for (Future<Reserva> tentativa : tentativas) {
                    try {
                        donos.add(tentativa.get().getUsuario().getEmail());
                    } catch (ExecutionException e) {
                        assertThat(e.getCause()).hasMessageContaining("já está ocupado");
                    }
                }
                assertThat(donos).as("donos do assento " + assento).hasSize(1);
                assertThat(reservaRepository.findAtivasBySessaoId(sessao.getId(), LocalDateTime.now()))
                        .filteredOn(r -> assento.equals(r.getAssentos()))
                        .as("reservas ativas para " + assento).hasSize(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @WithMockUser(username = CLIENTE)
    void mapaMostraSoOsAssentosDaSala() throws Exception {
        mvc.perform(get("/reservas/sessao/" + sessao.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-seat=\"H10\"")))
                .andExpect(content().string(not(containsString("data-seat=\"I1\""))));
    }

    @Test
    @WithMockUser(username = CLIENTE)
    void mapaDeSessaoPassadaVoltaParaOFilme() throws Exception {
        Sessao passada = salvarSessao(LocalDateTime.now().minusHours(1), 100, true);

        mvc.perform(get("/reservas/sessao/" + passada.getId()))
                .andExpect(redirectedUrl("/filmes/" + passada.getFilme().getId()));
    }
}
