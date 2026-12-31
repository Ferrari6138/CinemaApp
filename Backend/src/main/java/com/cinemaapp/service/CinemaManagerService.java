package com.cinemaapp.service;

import com.cinemaapp.models.Audio;
import com.cinemaapp.models.Cinema;
import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Genero;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.CinemaRepository;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.GeneroRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.tmdb.TmdbClient;
import com.cinemaapp.tmdb.TmdbMovieDetails;
import com.cinemaapp.tmdb.TmdbMovieSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Automação que mantém o catálogo "vivo": importa lançamentos recentes do TMDB,
 * tira de cartaz os filmes que ele mesmo importou e que não estão mais em cartaz
 * no TMDB, e garante que todo filme em cartaz tenha sessões futuras suficientes -
 * como faria um gestor de cinema cuidando da programação.
 */
@Service
public class CinemaManagerService {

    private static final Logger log = LoggerFactory.getLogger(CinemaManagerService.class);

    private final TmdbClient tmdbClient;
    private final FilmeRepository filmeRepository;
    private final GeneroRepository generoRepository;
    private final SessaoRepository sessaoRepository;
    private final CinemaRepository cinemaRepository;
    private final SessaoService sessaoService;
    private final LancamentoService lancamentoService;

    @Value("${app.cinema.preco-padrao:28.00}")
    private BigDecimal precoPadrao;

    @Value("${app.cinema.minimo-sessoes-futuras:3}")
    private int minimoSessoesFuturas;

    @Value("${app.cinema.dias-sessoes-futuras:14}")
    private int diasSessoesFuturas;

    @Value("${app.cinema.salas:Sala 1,Sala 2,Sala 3,Sala 4}")
    private List<String> salas;

    @Value("${app.cinema.horarios:14:00,17:00,20:00}")
    private List<String> horarios;

    @Value("${app.cinema.capacidade-padrao:100}")
    private int capacidadePadrao;

    public CinemaManagerService(TmdbClient tmdbClient, FilmeRepository filmeRepository,
                                 GeneroRepository generoRepository, SessaoRepository sessaoRepository,
                                 CinemaRepository cinemaRepository, SessaoService sessaoService,
                                 LancamentoService lancamentoService) {
        this.lancamentoService = lancamentoService;
        this.tmdbClient = tmdbClient;
        this.filmeRepository = filmeRepository;
        this.generoRepository = generoRepository;
        this.sessaoRepository = sessaoRepository;
        this.cinemaRepository = cinemaRepository;
        this.sessaoService = sessaoService;
    }

    public record Resultado(int filmesImportados, int filmesRemovidos, int sessoesCriadas, int lancamentos) {}

    @Transactional
    public Resultado executar() {
        List<TmdbMovieSummary> emCartazTmdb = tmdbClient.buscarFilmesEmCartaz();

        int filmesImportados = importarFilmesRecentes(emCartazTmdb);
        completarImportados();
        // Lista vazia é falta de chave ou falha do TMDB, não um cinema sem filmes: sem este
        // cuidado, uma queda do TMDB tiraria de cartaz tudo o que foi importado
        int filmesRemovidos = emCartazTmdb.isEmpty() ? 0 : atualizarStatusCartaz(emCartazTmdb);
        int sessoesCriadas = gerarSessoesFuturas();
        // transação própria: uma falha nas estreias não desfaz filmes e sessões
        int lancamentos = 0;
        try {
            lancamentos = lancamentoService.atualizar();
        } catch (RuntimeException e) {
            log.error("Falha ao atualizar as estreias", e);
        }

        log.info("Gestor de cinema: {} filme(s) importado(s), {} filme(s) tirado(s) de cartaz, {} sessão(ões) criada(s), {} estreia(s) a caminho.",
                filmesImportados, filmesRemovidos, sessoesCriadas, lancamentos);
        return new Resultado(filmesImportados, filmesRemovidos, sessoesCriadas, lancamentos);
    }

    @Transactional
    public int importarFilmesRecentes(List<TmdbMovieSummary> emCartazTmdb) {
        int importados = 0;

        for (TmdbMovieSummary resumo : emCartazTmdb) {
            if (resumo.getId() == null || resumo.getTitle() == null
                    || filmeRepository.existsByTmdbId(resumo.getId())) {
                continue;
            }

            Filme filme = new Filme();
            filme.setTmdbId(resumo.getId());
            filme.setTitulo(resumo.getTitle());
            filme.setDescricao(resumo.getOverview());
            filme.setAno(extrairAno(resumo.getReleaseDate()));
            filme.setPreco(precoPadrao);
            filme.setEmCartaz(true);
            filme.setIdiomaOriginal(resumo.getOriginalLanguage());
            if (resumo.getPosterPath() != null && !resumo.getPosterPath().isBlank()) {
                filme.setImagem("https://image.tmdb.org/t/p/w500" + resumo.getPosterPath());
            }

            TmdbMovieDetails detalhes = tmdbClient.buscarDetalhes(resumo.getId());
            if (detalhes != null) {
                filme.setDuracao(detalhes.getRuntime());
                filme.setGeneros(mapearGeneros(detalhes.getGenres()));
                filme.setClassificacao(detalhes.getClassificacaoBrasil());
            }

            filmeRepository.save(filme);
            importados++;
        }
        return importados;
    }

    /**
     * Busca a classificação dos filmes importados que estão sem ela ou que a importação
     * antiga marcou como "Livre" sem consultar. Se o TMDB não tiver, fica "não informada".
     * Completa também o idioma original dos importados antes de ele ser guardado.
     */
    @Transactional
    public void completarImportados() {
        List<Filme> semClassificacao = filmeRepository.findImportadosSemClassificacaoConfiavel();
        Set<Filme> incompletos = new LinkedHashSet<>(semClassificacao);
        incompletos.addAll(filmeRepository.findImportadosSemIdioma());
        for (Filme filme : incompletos) {
            TmdbMovieDetails detalhes = tmdbClient.buscarDetalhes(filme.getTmdbId());
            if (detalhes == null) continue;
            if (semClassificacao.contains(filme)) filme.setClassificacao(detalhes.getClassificacaoBrasil());
            if (filme.getIdiomaOriginal() == null) filme.setIdiomaOriginal(detalhes.getOriginalLanguage());
            filmeRepository.save(filme);
        }
    }

    /**
     * Sincroniza o status "em cartaz" apenas dos filmes que o próprio gestor importou
     * (tmdbId != null). Filmes cadastrados manualmente pelo admin nunca são tocados aqui.
     */
    @Transactional
    public int atualizarStatusCartaz(List<TmdbMovieSummary> emCartazTmdb) {
        Set<Long> idsEmCartaz = new HashSet<>();
        for (TmdbMovieSummary resumo : emCartazTmdb) {
            if (resumo.getId() != null) idsEmCartaz.add(resumo.getId());
        }

        int removidos = 0;
        for (Filme filme : filmeRepository.findAll()) {
            if (filme.getTmdbId() == null) continue; // cadastrado manualmente, não mexe

            boolean deveEstarEmCartaz = idsEmCartaz.contains(filme.getTmdbId());
            boolean estaEmCartaz = filme.isEmCartaz();

            if (deveEstarEmCartaz && !estaEmCartaz) {
                filme.setEmCartaz(true);
                filmeRepository.save(filme);
            } else if (!deveEstarEmCartaz && estaEmCartaz) {
                filme.setEmCartaz(false);
                filmeRepository.save(filme);
                desativarSessoesFuturas(filme);
                removidos++;
            }
        }
        return removidos;
    }

    private void desativarSessoesFuturas(Filme filme) {
        List<Sessao> futuras = sessaoRepository.findFuturasByFilmeId(filme.getId(), LocalDateTime.now());
        for (Sessao sessao : futuras) {
            sessao.setAtiva(false);
            sessaoRepository.save(sessao);
        }
    }

    @Transactional
    public int gerarSessoesFuturas() {
        LocalDateTime agora = LocalDateTime.now();
        List<Filme> filmes = filmeRepository.findAll().stream()
                .filter(Filme::isEmCartaz)
                .toList();
        List<Cinema> cinemas = cinemaRepository.findAll();
        if (cinemas.isEmpty()) {
            log.warn("Nenhum cinema cadastrado - gestor não pode gerar sessões automaticamente.");
            return 0;
        }
        List<Sessao> pausadas = sessaoRepository.findPausadas(agora);
        int totalCriadas = 0;

        for (Filme filme : filmes) {
            int futuras = sessaoRepository.findFuturasByFilmeId(filme.getId(), agora).size()
                    + (int) pausadas.stream().filter(p -> p.getFilme().getId().equals(filme.getId())).count();
            int faltam = minimoSessoesFuturas - futuras;
            if (faltam <= 0) continue;

            int criadas = 0;
            LocalDate dia = LocalDate.now().plusDays(1);
            LocalDate limite = LocalDate.now().plusDays(diasSessoesFuturas);

            busca:
            while (criadas < faltam && !dia.isAfter(limite)) {
                for (String horarioStr : horarios) {
                    for (Cinema cinema : cinemas) {
                        for (String sala : salas) {
                            if (criadas >= faltam) break busca;

                            LocalDateTime dataHora = dia.atTime(LocalTime.parse(horarioStr.trim()));
                            Sessao sessao = new Sessao();
                            sessao.setFilme(filme);
                            sessao.setCinema(cinema);
                            sessao.setDataHora(dataHora);
                            sessao.setSala(sala);
                            sessao.setCapacidade(capacidadePadrao);
                            sessao.setAtiva(true);
                            sessao.setAudio(audioDaVez(filme, futuras + criadas));
                            if (pausadas.stream().anyMatch(p -> mesmaSala(p, sessao)) || sessaoService.buscarConflito(sessao).isPresent()) {
                                continue; // sala já ocupada, ou guardada por uma sessão pausada, durante essa exibição
                            }
                            sessaoRepository.save(sessao);
                            criadas++;
                            totalCriadas++;
                        }
                    }
                }
                dia = dia.plusDays(1);
            }
        }
        return totalCriadas;
    }

    private static boolean mesmaSala(Sessao a, Sessao b) {
        return a.getCinema() != null && a.getCinema().getId().equals(b.getCinema().getId()) && a.getSala().equals(b.getSala())
                && a.getDataHora().isBefore(b.getTermino()) && b.getDataHora().isBefore(a.getTermino());
    }

    // Filme em português passa com o áudio original; os outros alternam dublado e legendado.
    // Sem saber o idioma, a sessão fica com o áudio "não informado"
    private static Audio audioDaVez(Filme filme, int posicao) {
        if (filme.getIdiomaOriginal() == null) return null;
        if ("pt".equals(filme.getIdiomaOriginal())) return Audio.ORIGINAL;
        return posicao % 2 == 0 ? Audio.DUBLADO : Audio.LEGENDADO;
    }

    private List<Genero> mapearGeneros(List<TmdbMovieDetails.TmdbGenre> generosTmdb) {
        List<Genero> generos = new ArrayList<>();
        if (generosTmdb == null) return generos;
        for (TmdbMovieDetails.TmdbGenre g : generosTmdb) {
            if (g.getName() == null || g.getName().isBlank()) continue;
            Genero genero = generoRepository.findByNomeIgnoreCase(g.getName())
                    .orElseGet(() -> generoRepository.save(new Genero(g.getName())));
            generos.add(genero);
        }
        return generos;
    }

    private Integer extrairAno(String releaseDate) {
        if (releaseDate == null || releaseDate.length() < 4) return null;
        try {
            return Integer.parseInt(releaseDate.substring(0, 4));
        } catch (NumberFormatException | DateTimeParseException e) {
            return null;
        }
    }
}
