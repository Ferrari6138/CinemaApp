package com.cinemaapp.service;

import com.cinemaapp.models.Lancamento;
import com.cinemaapp.repository.LancamentoRepository;
import com.cinemaapp.tmdb.TmdbClient;
import com.cinemaapp.tmdb.TmdbMovieSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Área "Em breve": os filmes que vão estrear no Brasil, segundo o TMDB. */
@Service
public class LancamentoService {

    private static final int DIAS_A_FRENTE = 120;

    private final TmdbClient tmdbClient;
    private final LancamentoRepository repository;
    private final TransactionTemplate transacao;

    public LancamentoService(TmdbClient tmdbClient, LancamentoRepository repository, PlatformTransactionManager transacoes) {
        this.transacao = new TransactionTemplate(transacoes);
        this.transacao.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tmdbClient = tmdbClient;
        this.repository = repository;
    }

    public List<Lancamento> proximos() {
        return repository.findProximos(LocalDate.now());
    }

    /** Troca a lista pela do TMDB e devolve quantas estreias ela tem. Se o TMDB não responder, a lista fica como está. */
    // uma por vez, e a próxima só começa depois de esta estar gravada: a busca da partida do site pode
    // coincidir com o gestor. A transação é própria, para uma falha aqui não desfazer o trabalho de quem chamou
    public synchronized int atualizar() {
        LocalDate hoje = LocalDate.now();
        List<TmdbMovieSummary> encontrados = tmdbClient.buscarLancamentos(hoje.plusDays(1), hoje.plusDays(DIAS_A_FRENTE));
        if (encontrados.isEmpty()) return 0;
        return transacao.execute(t -> gravar(encontrados, hoje));
    }

    private int gravar(List<TmdbMovieSummary> encontrados, LocalDate hoje) {
        Map<Long, Lancamento> guardados = repository.findAll().stream()
                .collect(Collectors.toMap(Lancamento::getTmdbId, Function.identity()));
        int total = 0;
        for (TmdbMovieSummary resumo : encontrados) {
            LocalDate estreia = data(resumo.getReleaseDate());
            if (resumo.getId() == null || resumo.getTitle() == null || resumo.getTitle().length() > 255
                    || Boolean.TRUE.equals(resumo.getAdult()) || estreia == null || !estreia.isAfter(hoje)) continue;
            Lancamento l = guardados.containsKey(resumo.getId()) ? guardados.remove(resumo.getId()) : new Lancamento();
            l.setTmdbId(resumo.getId());
            l.setTitulo(resumo.getTitle());
            l.setSinopse(resumo.getOverview());
            l.setImagem(resumo.getPosterPath() == null || resumo.getPosterPath().isBlank() ? null
                    : "https://image.tmdb.org/t/p/w500" + resumo.getPosterPath());
            l.setEstreia(estreia);
            repository.save(l);
            total++;
        }
        repository.deleteAll(guardados.values()); // adiados para longe, cancelados ou já em cartaz
        return total;
    }

    private static LocalDate data(String texto) {
        try {
            return texto == null || texto.isBlank() ? null : LocalDate.parse(texto);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
