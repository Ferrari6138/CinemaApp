package com.cinemaapp;

import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.service.EncontroService;
import com.cinemaapp.service.EncontroService.Entrada;
import com.cinemaapp.service.EncontroService.Estado;
import com.cinemaapp.service.EncontroService.Pessoa;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.SessaoService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Amigos que escolhem poltronas juntos. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EncontroTests {

    @Autowired private MockMvc mvc;
    @Autowired private SessaoService sessaoService;
    @Autowired private ReservaService reservaService;
    @Autowired private SessaoRepository sessaoRepository;
    @Autowired private FilmeRepository filmeRepository;

    private final AtomicLong relogio = new AtomicLong(1_000_000);
    private EncontroService encontros;
    private Sessao sessao;

    @BeforeEach
    void preparar() {
        encontros = new EncontroService(sessaoService, relogio::get);
        Filme filme = new Filme();
        filme.setTitulo("Filme " + UUID.randomUUID());
        filme.setPreco(new BigDecimal("20.00"));
        sessao = new Sessao();
        sessao.setFilme(filmeRepository.save(filme));
        sessao.setSala("Sala " + UUID.randomUUID());
        sessao.setCapacidade(80);
        sessao.setDataHora(LocalDateTime.now().plusDays(2));
        sessao.setAtiva(true);
        sessao = sessaoRepository.save(sessao);
    }

    private Estado escolher(Entrada quem, String... poltronas) {
        return encontros.atualizar(quem.codigo(), quem.chave(), List.of(poltronas), false, false);
    }

    private static List<String> lugares(Estado e, String nome) {
        return e.pessoas().stream().filter(p -> p.nome().equals(nome)).map(Pessoa::poltronas).findFirst().orElse(null);
    }

    @Test
    void cadaUmVeOsLugaresDosOutros() {
        Entrada ana = encontros.criar(sessao.getId(), "  Ana\n ", "1"), bia = encontros.entrar(ana.codigo().toLowerCase(), "Bia", "2");
        escolher(ana, "C4", "C5");
        Estado visto = escolher(bia, "C6");
        assertThat(lugares(visto, "Ana")).containsExactly("C4", "C5");
        assertThat(lugares(visto, "Bia")).containsExactly("C6");
        assertThat(visto.pessoas()).filteredOn(Pessoa::eu).extracting(Pessoa::nome).containsExactly("Bia");
        assertThat(visto.pessoas()).extracting(Pessoa::cor).doesNotHaveDuplicates();
    }

    @Test
    void poltronaDisputadaFicaComQuemChegouPrimeiroEAsInvalidasSaoIgnoradas() {
        Entrada ana = encontros.criar(sessao.getId(), "Ana", "1"), bia = encontros.entrar(ana.codigo(), "Bia", "2");
        escolher(ana, "C4");
        assertThat(lugares(escolher(bia, "C4", "C5", "J9", "<b>"), "Bia")).containsExactly("C5"); // a sala vai até H10
        escolher(ana);
        assertThat(lugares(escolher(bia, "C4"), "Bia")).containsExactly("C4");
    }

    @Test
    void combinarNaoReservaEAVendaDeFoiraApareceParaOGrupo() {
        Entrada ana = encontros.criar(sessao.getId(), "Ana", "1");
        assertThat(escolher(ana, "C4").ocupadas()).isEmpty();
        assertThat(sessaoService.getAssentosOcupados(sessao.getId())).isEmpty();
        reservaService.criarReserva(sessao.getId(), "C4", "cliente@cinema.com"); // outra pessoa foi mais rápida
        relogio.addAndGet(3_000);
        assertThat(escolher(ana, "C4").ocupadas()).containsExactly("C4");
    }

    @Test
    void quemSomeSoltaOLugarMasQuemFoiPagarNao() {
        Entrada ana = encontros.criar(sessao.getId(), "Ana", "1"), bia = encontros.entrar(ana.codigo(), "Bia", "2"), caio = encontros.entrar(ana.codigo(), "Caio", "3");
        escolher(ana, "C4");
        encontros.atualizar(bia.codigo(), bia.chave(), List.of("C5"), true, false);
        relogio.addAndGet(40_000);
        Estado visto = escolher(caio, "C4", "C5");
        assertThat(visto.pessoas()).extracting(Pessoa::nome).containsExactly("Bia", "Caio");
        assertThat(lugares(visto, "Caio")).containsExactly("C4");
        assertThat(visto.pessoas()).filteredOn(Pessoa::comprando).extracting(Pessoa::nome).containsExactly("Bia");
        // quem voltou continua no grupo, sem tomar de volta o lugar que outro pegou
        assertThat(lugares(escolher(ana, "C4"), "Ana")).isEmpty();
    }

    @Test
    void sessaoComecaParaTodosNoMesmoPonto() {
        Entrada ana = encontros.criar(sessao.getId(), "Ana", "1"), bia = encontros.entrar(ana.codigo(), "Bia", "2");
        assertThat(escolher(bia).sessaoHa()).isNull();
        encontros.atualizar(ana.codigo(), ana.chave(), List.of(), false, true);
        relogio.addAndGet(4_000);
        Estado visto = encontros.atualizar(bia.codigo(), bia.chave(), List.of(), false, true); // entra na que já começou
        assertThat(visto.sessaoHa()).isEqualTo(4_000);
        assertThat(visto.quemComecou()).isEqualTo("Ana");
        relogio.addAndGet(61_000);
        assertThat(escolher(bia).sessaoHa()).isNull();
    }

    @Test
    void limites() {
        Entrada ana = encontros.criar(sessao.getId(), "Ana", "1");
        for (int i = 1; i < EncontroService.MAXIMO_DE_PESSOAS; i++) encontros.entrar(ana.codigo(), "Pessoa " + i, "x" + i);
        assertThatThrownBy(() -> encontros.entrar(ana.codigo(), "Sobra", "9")).hasMessageContaining("já tem 8 pessoas");
        assertThatThrownBy(() -> encontros.criar(sessao.getId(), " \u200b\u202e ", "1")).hasMessageContaining("Escreva");
        assertThatThrownBy(() -> encontros.atualizar(ana.codigo(), "chave de outro", List.of(), false, false)).hasMessageContaining("não está mais");
        assertThatThrownBy(() -> { for (int i = 0; i < 200; i++) try { encontros.entrar("AAAA-BBBB-CCCC", "Curioso", "mau"); } catch (EncontroService.EncontroException e) { if (e.status == 429) throw e; } })
                .hasMessageContaining("Muitas tentativas");
        Entrada longo = encontros.criar(sessao.getId(), "😀".repeat(50), "2");
        assertThat(escolher(longo).pessoas().get(0).nome()).isEqualTo("😀".repeat(20));
    }

    @Test
    void grupoVazioEGrupoAbandonadoSomem() {
        Entrada ana = encontros.criar(sessao.getId(), "Ana", "1");
        encontros.sair(ana.codigo(), ana.chave());
        assertThat(encontros.abertos()).isZero();
        assertThatThrownBy(() -> encontros.entrar(ana.codigo(), "Bia", "2")).hasMessageContaining("não vale mais");
    }

    @Test
    void oitoAmigosNoMesmoInstanteNaoDividemAPoltrona() throws Exception {
        Entrada ana = encontros.criar(sessao.getId(), "Ana", "1");
        List<Entrada> todos = new ArrayList<>(List.of(ana));
        for (int i = 1; i < 8; i++) todos.add(encontros.entrar(ana.codigo(), "P" + i, "x" + i));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Estado>> tarefas = todos.stream().map(q -> (Callable<Estado>) () -> escolher(q, "D5")).toList();
            for (Future<Estado> f : pool.invokeAll(tarefas)) f.get();
        } finally { pool.shutdown(); }
        // ler sem mudar a escolha de ninguém: quem tem a poltrona continua pedindo por ela
        long donos = todos.stream().filter(q -> escolher(q, "D5").pessoas().stream().anyMatch(p -> p.eu() && p.poltronas().contains("D5"))).count();
        assertThat(donos).isEqualTo(1);
    }

    @Test
    void visitanteParticipaSemContaSemCookieESemToken() throws Exception {
        String criado = mvc.perform(post("/juntos").contentType(MediaType.APPLICATION_JSON).content("{\"sessaoId\":" + sessao.getId() + ",\"nome\":\"Ana\"}"))
                .andExpect(status().isOk()).andExpect(cookie().doesNotExist("CINEMA_SESSION")).andReturn().getResponse().getContentAsString();
        String codigo = JsonPath.read(criado, "$.codigo"), chave = JsonPath.read(criado, "$.chave");
        mvc.perform(post("/juntos/" + codigo + "/entrar").contentType(MediaType.APPLICATION_JSON).content("{\"nome\":\"<script>\"}")).andExpect(status().isOk());
        mvc.perform(post("/juntos/" + codigo).contentType(MediaType.APPLICATION_JSON).content("{\"chave\":\"" + chave + "\",\"poltronas\":[\"B2\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pessoas.length()").value(2)).andExpect(jsonPath("$.pessoas[0].poltronas[0]").value("B2"))
                // a chave de um não aparece para os outros
                .andExpect(jsonPath("$..chave").isEmpty());
        mvc.perform(post("/juntos/AAAA-BBBB-CCCC").contentType(MediaType.APPLICATION_JSON).content("{\"chave\":\"x\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.erro").exists());
        // um formulário de outro site não consegue mandar JSON
        mvc.perform(post("/juntos").contentType(MediaType.APPLICATION_FORM_URLENCODED).param("nome", "x")).andExpect(status().isUnsupportedMediaType());
    }
}
