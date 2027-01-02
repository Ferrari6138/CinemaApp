package com.cinemaapp.tmdb;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class TmdbClient {

    private static final Logger log = LoggerFactory.getLogger(TmdbClient.class);

    private final RestClient restClient;

    private final String apiKey;

    public TmdbClient(@Value("${app.tmdb.base-url:https://api.themoviedb.org/3}") String baseUrl,
                      @Value("${app.tmdb.api-key:}") String apiKey) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(comLimite()).build();
        this.apiKey = apiKey;
    }

    // sem limite, um TMDB travado seguraria o gestor e a conexão com o banco indefinidamente
    private static SimpleClientHttpRequestFactory comLimite() {
        SimpleClientHttpRequestFactory fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(5));
        fabrica.setReadTimeout(Duration.ofSeconds(10));
        return fabrica;
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    /** Filmes em cartaz nos cinemas, segundo o TMDB (região Brasil, idioma pt-BR). */
    public List<TmdbMovieSummary> buscarFilmesEmCartaz() {
        if (!isConfigured()) {
            log.info("TMDB desabilitado: nenhuma api-key configurada (app.tmdb.api-key / TMDB_API_KEY).");
            return Collections.emptyList();
        }
        try {
            TmdbListResponse response = restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/movie/now_playing")
                            .queryParam("api_key", apiKey)
                            .queryParam("language", "pt-BR")
                            .queryParam("region", "BR")
                            .queryParam("page", 1)
                            .build())
                    .retrieve()
                    .body(TmdbListResponse.class);
            return response != null && response.getResults() != null
                    ? response.getResults()
                    : Collections.emptyList();
        } catch (RestClientException e) {
            log.warn("Falha ao buscar filmes em cartaz no TMDB: {}", e.getClass().getSimpleName());
            return Collections.emptyList();
        }
    }

    /** Filmes com estreia nos cinemas do Brasil entre as duas datas, dos mais esperados aos menos (até 40). */
    public List<TmdbMovieSummary> buscarLancamentos(LocalDate de, LocalDate ate) {
        if (!isConfigured()) return Collections.emptyList();
        Map<Long, TmdbMovieSummary> filmes = new LinkedHashMap<>(); // um filme pode mudar de página entre as consultas
        try {
            for (int pagina = 1; pagina <= 2; pagina++) {
                int numero = pagina;
                TmdbListResponse resposta = restClient.get()
                        .uri(uri -> uri.path("/discover/movie")
                                .queryParam("api_key", apiKey)
                                .queryParam("language", "pt-BR")
                                .queryParam("region", "BR")
                                .queryParam("include_adult", false)
                                .queryParam("with_release_type", "{tipos}") // 2 e 3: estreia limitada e ampla nos cinemas
                                .queryParam("release_date.gte", de)
                                .queryParam("release_date.lte", ate)
                                .queryParam("sort_by", "popularity.desc")
                                .queryParam("page", numero)
                                .build("2|3"))
                        .retrieve()
                        .body(TmdbListResponse.class);
                if (resposta == null || resposta.getResults() == null) break;
                resposta.getResults().forEach(f -> filmes.putIfAbsent(f.getId(), f));
                if (resposta.getResults().size() < 20) break;
            }
        } catch (RestClientException e) {
            // só o tipo do erro: a mensagem traz o endereço consultado, com a chave da API
            log.warn("Falha ao buscar lançamentos no TMDB: {}", e.getClass().getSimpleName());
            return Collections.emptyList(); // meia lista apagaria estreias que continuam valendo
        }
        return List.copyOf(filmes.values());
    }

    /** Detalhes completos de um filme (duração, gêneros e classificação), necessários para importar corretamente. */
    public TmdbMovieDetails buscarDetalhes(Long tmdbId) {
        if (!isConfigured()) return null;
        try {
            return restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/movie/{id}")
                            .queryParam("api_key", apiKey)
                            .queryParam("language", "pt-BR")
                            .queryParam("append_to_response", "release_dates")
                            .build(tmdbId))
                    .retrieve()
                    .body(TmdbMovieDetails.class);
        } catch (RestClientException e) {
            log.warn("Falha ao buscar detalhes do filme TMDB {}: {}", tmdbId, e.getClass().getSimpleName());
            return null;
        }
    }
}
