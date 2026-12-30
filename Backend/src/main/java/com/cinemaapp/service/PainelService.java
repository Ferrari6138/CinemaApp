package com.cinemaapp.service;

import com.cinemaapp.repository.ReservaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Dados dos gráficos do painel, já na escala do desenho. */
@Service
public class PainelService {

    /** Barra horizontal; largura vai de 0 a 100. */
    public record Barra(String rotulo, String valor, String largura) {}

    /** Coluna de um dia, em unidades do SVG; caminho é null quando não houve reserva. */
    public record Coluna(int x, String rotulo, long total, String caminho, int topo, boolean comValor, boolean comRotulo) {}

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM");
    private static final int DIAS = 14, LARGURA = 40, BASE = 175, ALTURA = 140;

    private final ReservaRepository reservaRepository;
    private final SessaoService sessaoService;

    public PainelService(ReservaRepository reservaRepository, SessaoService sessaoService) {
        this.reservaRepository = reservaRepository;
        this.sessaoService = sessaoService;
    }

    public long poltronasVendidas() {
        return reservaRepository.sumPoltronasVendidas();
    }

    @Transactional(readOnly = true)
    public List<Barra> proximasSessoes(int quantas) {
        Map<Long, Long> ocupacao = new HashMap<>();
        for (Object[] linha : reservaRepository.somarOcupacaoPorSessao(LocalDateTime.now())) {
            ocupacao.put((Long) linha[0], ((Number) linha[1]).longValue());
        }
        return sessaoService.findFuturas().stream().limit(quantas).map(s -> {
            long lugares = ocupacao.getOrDefault(s.getId(), 0L);
            return new Barra(s.getFilme().getTitulo() + ", " + s.getDiaCurto() + " " + s.getHora(),
                    lugares + " de " + s.getCapacidade(), porcento(lugares, s.getCapacidade()));
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<Barra> receitaPorFilme(int quantos) {
        List<Object[]> linhas = reservaRepository.somarReceitaPorFilme(PageRequest.of(0, quantos));
        double maior = linhas.isEmpty() ? 1 : ((BigDecimal) linhas.get(0)[1]).doubleValue();
        return linhas.stream().map(l -> new Barra((String) l[0],
                String.format(Locale.of("pt", "BR"), "R$ %,.2f", (BigDecimal) l[1]),
                porcento(((BigDecimal) l[1]).doubleValue(), maior))).toList();
    }

    @Transactional(readOnly = true)
    public List<Coluna> reservasPorDia() {
        LocalDate inicio = LocalDate.now().minusDays(DIAS - 1);
        long[] totais = new long[DIAS];
        for (LocalDateTime data : reservaRepository.findDatasDesde(inicio.atStartOfDay())) {
            int i = (int) (data.toLocalDate().toEpochDay() - inicio.toEpochDay());
            if (i >= 0 && i < DIAS) totais[i]++;
        }
        int pico = 0;
        for (int i = 1; i < DIAS; i++) if (totais[i] > totais[pico]) pico = i;
        List<Coluna> colunas = new ArrayList<>();
        for (int i = 0; i < DIAS; i++) {
            int x = i * LARGURA, altura = (int) Math.round((double) totais[i] / Math.max(1, totais[pico]) * ALTURA);
            int reta = Math.max(0, altura - 4);
            String caminho = totais[i] == 0 ? null
                    : "M" + (x + 8) + " " + BASE + "v-" + reta + "q0-4 4-4h16q4 0 4 4v" + reta + "z";
            colunas.add(new Coluna(x, inicio.plusDays(i).format(DIA), totais[i], caminho, BASE - 7 - altura,
                    totais[i] > 0 && (i == pico || i == DIAS - 1), i % 2 == 1));
        }
        return colunas;
    }

    private static String porcento(double parte, double todo) {
        return String.format(Locale.ROOT, "%.1f", todo <= 0 ? 0 : Math.min(100, parte / todo * 100));
    }
}
