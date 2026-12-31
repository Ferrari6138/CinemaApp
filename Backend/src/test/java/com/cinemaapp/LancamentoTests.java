package com.cinemaapp;

import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Lancamento;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.LancamentoRepository;
import com.cinemaapp.service.CinemaManagerService;
import com.cinemaapp.service.LancamentoService;
import com.cinemaapp.tmdb.TmdbClient;
import com.cinemaapp.tmdb.TmdbMovieSummary;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Área "Em breve". A API do TMDB é simulada: aqui não há chave nem acesso a ela. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LancamentoTests {

    private static final LocalDate HOJE = LocalDate.now();

    @Autowired private MockMvc mvc;
    @Autowired private LancamentoService service;
    @Autowired private LancamentoRepository repository;
    @Autowired private FilmeRepository filmeRepository;
    @Autowired private CinemaManagerService gestor;
    @MockitoBean private TmdbClient tmdb;

    @BeforeEach @AfterEach
    void limpar() {
        repository.deleteAll();
    }

    private static TmdbMovieSummary filme(long id, String titulo, String estreia) {
        TmdbMovieSummary f = new TmdbMovieSummary();
        f.setId(id);
        f.setTitle(titulo);
        f.setReleaseDate(estreia);
        f.setPosterPath("/" + id + ".jpg");
        return f;
    }

    private void tmdbResponde(TmdbMovieSummary... filmes) {
        when(tmdb.buscarLancamentos(any(), any())).thenReturn(List.of(filmes));
    }

    private List<String> titulos() {
        return service.proximos().stream().map(Lancamento::getTitulo).toList();
    }

    @Test
    void guardaSoEstreiasFuturasEmOrdemDeData() {
        tmdbResponde(filme(1, "Depois", HOJE.plusDays(20).toString()), filme(2, "Antes", HOJE.plusDays(3).toString()),
                filme(3, "Hoje", HOJE.toString()), filme(4, "Sem data", ""), filme(5, "Data ruim", "2027"));
        assertThat(service.atualizar()).isEqualTo(2);
        assertThat(titulos()).containsExactly("Antes", "Depois");
    }

    @Test
    void atualizaAdiadosTiraQuemSaiuEResisteAQuedaDoTmdb() {
        tmdbResponde(filme(1, "Adiado", HOJE.plusDays(3).toString()), filme(2, "Cancelado", HOJE.plusDays(4).toString()));
        service.atualizar();
        tmdbResponde(filme(1, "Adiado", HOJE.plusDays(40).toString()));
        service.atualizar();
        assertThat(service.proximos()).singleElement().extracting(Lancamento::getEstreia).isEqualTo(HOJE.plusDays(40));

        tmdbResponde(); // sem resposta
        service.atualizar();
        assertThat(titulos()).containsExactly("Adiado");
    }

    @Test
    void falhaNasEstreiasNaoDesfazOTrabalhoDoGestor() {
        when(tmdb.buscarLancamentos(any(), any())).thenThrow(new IllegalStateException("falha de propósito"));
        TmdbMovieSummary novo = filme(77100, "Importado", HOJE.minusDays(3).toString());
        when(tmdb.buscarFilmesEmCartaz()).thenReturn(List.of(novo));
        assertThat(gestor.executar().lancamentos()).isZero();
        assertThat(filmeRepository.existsByTmdbId(77100L)).isTrue();
    }

    @Test
    void filmeQueJaEstaEmCartazNaoApareceEmBreve() {
        Filme f = new Filme();
        f.setTitulo("Já chegou");
        f.setTmdbId(77001L);
        f.setEmCartaz(true);
        filmeRepository.save(f);
        tmdbResponde(filme(77001, "Já chegou", HOJE.plusDays(3).toString()), filme(2, "Outro", HOJE.plusDays(4).toString()));
        service.atualizar();
        assertThat(titulos()).containsExactly("Outro");
    }

    @Test
    void visitanteVeAsEstreiasESemElasAPaginaExplica() throws Exception {
        mvc.perform(get("/filmes")).andExpect(content().string(not(containsString("id=\"em-breve\""))));
        mvc.perform(get("/filmes/em-breve")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Nenhuma estreia anunciada")));

        TmdbMovieSummary f = filme(9, "Estreia <b>1</b>", LocalDate.of(HOJE.getYear() + 1, 1, 7).toString());
        f.setOverview("Uma história.");
        tmdbResponde(f);
        service.atualizar();
        for (String url : List.of("/filmes", "/filmes/em-breve")) {
            mvc.perform(get(url)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("Estreia &lt;b&gt;1&lt;/b&gt;")))
                    .andExpect(content().string(containsString("Estreia em 7 de janeiro")))
                    .andExpect(content().string(containsString("https://image.tmdb.org/t/p/w500/9.jpg")));
        }
    }

    @Test
    void clientePedeEstreiasNosCinemasDoBrasilESegueAsPaginas() throws Exception {
        AtomicReference<String> consulta = new AtomicReference<>();
        AtomicInteger pedidos = new AtomicInteger();
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/discover/movie", troca -> {
            consulta.set(troca.getRequestURI().getQuery());
            boolean primeira = pedidos.incrementAndGet() == 1;
            StringBuilder itens = new StringBuilder();
            for (int i = 0; i < (primeira ? 20 : 3); i++) {
                itens.append(i == 0 ? "" : ",").append("{\"id\":").append(primeira ? i : 19 + i).append(",\"title\":\"F\",\"release_date\":\"2027-01-07\"}");
            }
            byte[] corpo = ("{\"results\":[" + itens + "]}").getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(pedidos.get() > 2 ? 500 : 200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        servidor.start();
        try {
            TmdbClient real = new TmdbClient("http://127.0.0.1:" + servidor.getAddress().getPort(), "chave");
            assertThat(real.buscarLancamentos(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 30)))
                    .as("o filme repetido nas duas páginas conta uma vez").hasSize(22);
            assertThat(consulta.get()).contains("region=BR", "with_release_type=2|3", "release_date.gte=2027-01-01",
                    "release_date.lte=2027-04-30", "page=2");
            assertThat(real.buscarLancamentos(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 30))).as("falha vira lista vazia").isEmpty();
        } finally {
            servidor.stop(0);
        }
    }
}
