package com.cinemaapp;

import com.cinemaapp.models.Filme;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.service.CinemaManagerService;
import com.cinemaapp.tmdb.TmdbClient;
import com.cinemaapp.tmdb.TmdbMovieDetails;
import com.cinemaapp.tmdb.TmdbMovieSummary;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class TmdbTests {

    @Autowired private CinemaManagerService gestor;
    @Autowired private FilmeRepository filmeRepository;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private TmdbClient tmdb;

    private static String json(String lancamentosBrasil) {
        return "{\"id\":1,\"runtime\":100,\"genres\":[],\"release_dates\":{\"results\":["
                + "{\"iso_3166_1\":\"US\",\"release_dates\":[{\"certification\":\"R\",\"type\":3}]}"
                + (lancamentosBrasil == null ? "" : ",{\"iso_3166_1\":\"BR\",\"release_dates\":[" + lancamentosBrasil + "]}")
                + "]}}";
    }

    private static String lancamento(String classificacao, int tipo) {
        return "{\"certification\":\"" + classificacao + "\",\"type\":" + tipo + ",\"note\":\"\"}";
    }

    private static TmdbMovieDetails detalhes(String lancamentosBrasil) throws Exception {
        return new ObjectMapper().readValue(json(lancamentosBrasil), TmdbMovieDetails.class);
    }

    @ParameterizedTest
    @CsvSource({"16,16", "L,L", "A14,14", "AL,L", "'',", "PG-13,"})
    void leAClassificacaoBrasileira(String tmdb, String esperada) throws Exception {
        assertThat(detalhes(lancamento(tmdb, 3)).getClassificacaoBrasil()).isEqualTo(esperada);
    }

    @Test
    void prefereOLancamentoNosCinemasEIgnoraOutrosPaises() throws Exception {
        assertThat(detalhes(lancamento("12", 4) + "," + lancamento("16", 3)).getClassificacaoBrasil()).isEqualTo("16");
        assertThat(detalhes(lancamento("", 3) + "," + lancamento("18", 4)).getClassificacaoBrasil()).isEqualTo("18");
        assertThat(detalhes(null).getClassificacaoBrasil()).isNull();
    }

    @Test
    void clientePedeAsClassificacoesJuntoComOsDetalhes() throws Exception {
        AtomicReference<String> consulta = new AtomicReference<>();
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/movie/7", troca -> {
            consulta.set(troca.getRequestURI().getQuery());
            byte[] corpo = json(lancamento("18", 3)).getBytes(StandardCharsets.UTF_8);
            troca.getResponseHeaders().add("Content-Type", "application/json");
            troca.sendResponseHeaders(200, corpo.length);
            troca.getResponseBody().write(corpo);
            troca.close();
        });
        servidor.start();
        try {
            TmdbClient real = new TmdbClient("http://127.0.0.1:" + servidor.getAddress().getPort(), "chave");
            assertThat(real.buscarDetalhes(7L).getClassificacaoBrasil()).isEqualTo("18");
            assertThat(consulta.get()).contains("append_to_response=release_dates");
        } finally {
            servidor.stop(0);
        }
    }

    private Filme importado(long tmdbId, String classificacaoNoBanco) {
        Filme f = new Filme();
        f.setTitulo("Importado " + tmdbId);
        f.setTmdbId(tmdbId);
        f = filmeRepository.save(f);
        jdbc.update("update filmes set classificacao = ? where id = ?", classificacaoNoBanco, f.getId());
        return f;
    }

    private String classificacao(Filme f) {
        return filmeRepository.findById(f.getId()).orElseThrow().getClassificacao();
    }

    @Test
    void corrigeOsMarcadosComoLivreSemMexerNosDemais() throws Exception {
        Filme terror = importado(901, "Livre"), semDado = importado(902, "Livre"), foraDoAr = importado(903, "Livre");
        Filme ajustadoPeloAdmin = importado(904, "L");
        when(tmdb.buscarDetalhes(901L)).thenReturn(detalhes(lancamento("18", 3)));
        when(tmdb.buscarDetalhes(902L)).thenReturn(detalhes(null));
        when(tmdb.buscarDetalhes(904L)).thenReturn(detalhes(lancamento("10", 3)));

        gestor.executar(); // o TMDB simulado devolve lista vazia, como em uma queda

        assertThat(classificacao(terror)).isEqualTo("18");
        assertThat(classificacao(semDado)).isNull();
        assertThat(classificacao(foraDoAr)).isEqualTo("L");
        assertThat(classificacao(ajustadoPeloAdmin)).isEqualTo("L");
        assertThat(filmeRepository.findById(terror.getId()).orElseThrow().isEmCartaz())
                .as("queda do TMDB não tira filmes de cartaz").isTrue();
    }

    @Test
    void filmeNovoEntraComAClassificacaoReal() throws Exception {
        TmdbMovieSummary resumo = new ObjectMapper().readValue(
                "{\"id\":950,\"title\":\"Novo\",\"adult\":false,\"release_date\":\"2026-12-01\"}", TmdbMovieSummary.class);
        when(tmdb.buscarDetalhes(950L)).thenReturn(detalhes(lancamento("14", 3)));

        gestor.importarFilmesRecentes(List.of(resumo));

        assertThat(filmeRepository.findAll().stream().filter(f -> Long.valueOf(950).equals(f.getTmdbId()))
                .findFirst().orElseThrow().getClassificacao()).isEqualTo("14");
    }
}
