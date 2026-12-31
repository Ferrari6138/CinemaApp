package com.cinemaapp.tmdb;

import com.cinemaapp.models.Filme;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

@JsonIgnoreProperties(ignoreUnknown = true)
public class TmdbMovieDetails {

    private Long id;
    private Integer runtime;
    private List<TmdbGenre> genres;

    @JsonProperty("original_language")
    private String originalLanguage;

    @JsonProperty("release_dates")
    private TmdbReleaseDates releaseDates;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Integer getRuntime() { return runtime; }
    public void setRuntime(Integer runtime) { this.runtime = runtime; }

    public List<TmdbGenre> getGenres() { return genres; }
    public void setGenres(List<TmdbGenre> genres) { this.genres = genres; }

    public String getOriginalLanguage() { return originalLanguage; }
    public void setOriginalLanguage(String originalLanguage) { this.originalLanguage = originalLanguage; }

    public TmdbReleaseDates getReleaseDates() { return releaseDates; }
    public void setReleaseDates(TmdbReleaseDates releaseDates) { this.releaseDates = releaseDates; }

    /** Classificação indicativa brasileira ("L", "10"... "18"), ou null se o TMDB não a tiver. */
    public String getClassificacaoBrasil() {
        if (releaseDates == null || releaseDates.results() == null) return null;
        return releaseDates.results().stream()
                .filter(pais -> "BR".equals(pais.pais()) && pais.lancamentos() != null)
                .flatMap(pais -> pais.lancamentos().stream())
                // o lançamento nos cinemas (tipo 3) vale mais que o digital, a TV etc.
                .sorted(Comparator.comparing(l -> !Integer.valueOf(3).equals(l.tipo())))
                .map(l -> Filme.normalizarClassificacao(l.classificacao()))
                .filter(c -> c != null && CLASSIFICACOES.contains(c))
                .findFirst()
                .orElse(null);
    }

    private static final Set<String> CLASSIFICACOES = Set.of("L", "10", "12", "14", "16", "18");

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TmdbReleaseDates(List<TmdbPais> results) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TmdbPais(@JsonProperty("iso_3166_1") String pais,
                           @JsonProperty("release_dates") List<TmdbLancamento> lancamentos) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TmdbLancamento(@JsonProperty("certification") String classificacao,
                                 @JsonProperty("type") Integer tipo) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TmdbGenre {
        private Integer id;
        private String name;

        public Integer getId() { return id; }
        public void setId(Integer id) { this.id = id; }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
    }
}
