package com.cinemaapp.service;

import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.repository.SessaoRepository.Vendas;
import com.cinemaapp.service.PainelService.Barra;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Vendas de um período, pela data da sessão. */
@Service
public class RelatorioService {

    private static final Locale BR = Locale.of("pt", "BR");
    private static final int MAIOR_PERIODO = 366;

    private final SessaoRepository sessaoRepository;

    public RelatorioService(SessaoRepository sessaoRepository) {
        this.sessaoRepository = sessaoRepository;
    }

    /** Soma de um grupo de sessões. */
    public record Soma(String nome, long sessoes, long ingressos, long lugares, BigDecimal receita) {

        static Soma de(String nome, List<Vendas> vendas) {
            return new Soma(nome, vendas.size(), vendas.stream().mapToLong(Vendas::ingressos).sum(),
                    vendas.stream().mapToLong(Vendas::capacidade).sum(),
                    vendas.stream().map(Vendas::receita).reduce(BigDecimal.ZERO, BigDecimal::add));
        }

        public String getOcupacao() { return porcento(ingressos, lugares); }
        public String getReceitaFormatada() { return String.format(BR, "R$ %,.2f", receita); }
    }

    /** comparecimento é null enquanto nenhuma sessão com ingressos vendidos terminou o dia. */
    public record Relatorio(LocalDate de, LocalDate ate, Soma total, String comparecimento,
                            List<Soma> filmes, List<Soma> cinemas, List<Barra> dias, List<Barra> horarios) {}

    /** Sessões do período, sem as que foram pausadas antes de vender algum ingresso. */
    public List<Vendas> vendas(LocalDate de, LocalDate ate, Long cinemaId) {
        if (ate.isBefore(de)) throw new IllegalArgumentException("A data final precisa ser igual ou depois da inicial.");
        if (de.plusDays(MAIOR_PERIODO).isBefore(ate)) throw new IllegalArgumentException("Escolha um período de até um ano.");
        return sessaoRepository.somarVendas(de.atStartOfDay(), ate.plusDays(1).atStartOfDay(), cinemaId == null ? 0L : cinemaId)
                .stream().filter(v -> Boolean.TRUE.equals(v.ativa()) || v.ingressos() > 0).toList();
    }

    public Relatorio montar(LocalDate de, LocalDate ate, Long cinemaId) {
        List<Vendas> vendas = vendas(de, ate, cinemaId);
        LocalDateTime hoje = LocalDate.now().atStartOfDay();
        List<Vendas> passadas = vendas.stream().filter(v -> v.dataHora().isBefore(hoje)).toList();
        long vendidos = passadas.stream().mapToLong(Vendas::ingressos).sum();
        long presentes = passadas.stream().mapToLong(Vendas::presentes).sum();
        return new Relatorio(de, ate, Soma.de("Total", vendas), vendidos == 0 ? null : porcento(presentes, vendidos),
                porFilme(vendas), somar(vendas, v -> v.cinema() == null ? "Sem cinema" : v.cinema()),
                barras(vendas, v -> v.dataHora().getDayOfWeek(), d -> d.getDisplayName(TextStyle.FULL, BR)),
                barras(vendas, v -> v.dataHora().getHour(), h -> String.format("%02dh", h)));
    }

    private static List<Soma> somar(List<Vendas> vendas, Function<Vendas, String> grupo) {
        return vendas.stream().collect(Collectors.groupingBy(grupo)).entrySet().stream()
                .map(e -> Soma.de(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(Soma::receita).reversed().thenComparing(Soma::nome)).toList();
    }

    // Dois filmes podem ter o mesmo título, como um original e a refilmagem: aí o ano separa um do outro
    private static List<Soma> porFilme(List<Vendas> vendas) {
        Map<String, Long> repetidos = vendas.stream().collect(Collectors.toMap(Vendas::filmeId, Vendas::filme, (a, b) -> a))
                .values().stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        return vendas.stream().collect(Collectors.groupingBy(Vendas::filmeId)).values().stream().map(lista -> {
            Vendas v = lista.getFirst();
            String nome = repetidos.get(v.filme()) == 1 ? v.filme() : v.filme() + " (" + (v.ano() == null ? "nº " + v.filmeId() : v.ano()) + ")";
            return Soma.de(nome, lista);
        }).sorted(Comparator.comparing(Soma::receita).reversed().thenComparing(Soma::nome)).toList();
    }

    private static <K extends Comparable<K>> List<Barra> barras(List<Vendas> vendas, Function<Vendas, K> grupo, Function<K, String> nome) {
        List<Barra> barras = new ArrayList<>();
        Map<K, List<Vendas>> porGrupo = vendas.stream().collect(Collectors.groupingBy(grupo, TreeMap::new, Collectors.toList()));
        porGrupo.forEach((chave, lista) -> {
            Soma s = Soma.de(nome.apply(chave), lista);
            barras.add(new Barra(s.nome(), s.getOcupacao(),
                    String.format(Locale.ROOT, "%.1f", s.lugares() == 0 ? 0 : Math.min(100, 100.0 * s.ingressos() / s.lugares()))));
        });
        return barras;
    }

    private static String porcento(long parte, long todo) {
        return String.format(BR, "%.1f%%", todo == 0 ? 0 : 100.0 * parte / todo);
    }

    /** Planilha com uma linha por sessão, no formato que o Excel em português abre direto. */
    public String planilha(LocalDate de, LocalDate ate, Long cinemaId) {
        DateTimeFormatter dia = DateTimeFormatter.ofPattern("dd/MM/yyyy"), hora = DateTimeFormatter.ofPattern("HH:mm");
        StringBuilder csv = new StringBuilder("\uFEFFData;Hora;Filme;Cinema;Sala;Poltronas;Ingressos;Entradas;Receita (R$)\r\n");
        for (Vendas v : vendas(de, ate, cinemaId)) {
            csv.append(String.join(";", v.dataHora().format(dia), v.dataHora().format(hora), celula(v.filme()), celula(v.cinema()),
                    celula(v.sala()), String.valueOf(v.capacidade()), String.valueOf(v.ingressos()), String.valueOf(v.presentes()),
                    String.format(BR, "%.2f", v.receita()))).append("\r\n");
        }
        return csv.toString();
    }

    // Um texto que começa com =, +, - ou @ seria executado como fórmula pela planilha
    private static String celula(String texto) {
        if (texto == null) return "";
        String seguro = texto.matches("(?s)[=+\\-@\t\r].*") ? "'" + texto : texto;
        return '"' + seguro.replace("\"", "\"\"") + '"';
    }
}
