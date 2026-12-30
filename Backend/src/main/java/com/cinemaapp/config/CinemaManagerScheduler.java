package com.cinemaapp.config;

import com.cinemaapp.service.CinemaManagerService;
import com.cinemaapp.service.LancamentoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CinemaManagerScheduler {

    private static final Logger log = LoggerFactory.getLogger(CinemaManagerScheduler.class);

    private final CinemaManagerService cinemaManagerService;
    private final LancamentoService lancamentoService;

    public CinemaManagerScheduler(CinemaManagerService cinemaManagerService, LancamentoService lancamentoService) {
        this.lancamentoService = lancamentoService;
        this.cinemaManagerService = cinemaManagerService;
    }

    // Primeira execução com a chave do TMDB: a área "Em breve" não espera a madrugada
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void buscarPrimeirosLancamentos() {
        try {
            if (lancamentoService.proximos().isEmpty()) lancamentoService.atualizar();
        } catch (Exception e) {
            log.error("Falha ao buscar os lançamentos", e);
        }
    }

    // Roda diariamente às 03:00 por padrão; ajustável via CINEMA_SCHEDULER_CRON
    @Scheduled(cron = "${app.cinema.scheduler.cron:0 0 3 * * *}")
    public void executarRotinaDiaria() {
        try {
            cinemaManagerService.executar();
        } catch (Exception e) {
            log.error("Falha ao executar o gestor de cinema automático", e);
        }
    }
}
