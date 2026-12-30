package com.cinemaapp.service;

import com.cinemaapp.models.Cinema;
import com.cinemaapp.models.SalaAcessivel;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.SalaAcessivelRepository;
import com.cinemaapp.repository.SessaoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Quais poltronas de cada sala são para cadeirante e para acompanhante. */
@Service
public class LugaresAcessiveis {

    public static final String CADEIRANTE = "cadeirante", ACOMPANHANTE = "acompanhante";

    /** Fila A, no nível da entrada e junto ao corredor: chega-se a ela sem degrau. */
    public static final Arranjo PADRAO = new Arranjo("A5,A6", "A4,A7");

    public record Arranjo(String cadeirante, String acompanhante) {}

    private final SalaAcessivelRepository repository;
    private final SessaoRepository sessaoRepository;

    public LugaresAcessiveis(SalaAcessivelRepository repository, SessaoRepository sessaoRepository) {
        this.repository = repository;
        this.sessaoRepository = sessaoRepository;
    }

    private Arranjo arranjo(Long cinemaId, String sala) {
        return cinemaId == null ? PADRAO : repository.findByCinemaIdAndSala(cinemaId, sala)
                .map(s -> new Arranjo(s.getCadeirante(), s.getAcompanhante())).orElse(PADRAO);
    }

    /** Poltrona e tipo ("cadeirante" ou "acompanhante"), só com lugares que existem nesta sessão. */
    public Map<String, String> daSessao(Sessao sessao) {
        Arranjo arranjo = arranjo(sessao.getCinema() == null ? null : sessao.getCinema().getId(), sessao.getSala());
        Set<String> existentes = MapaAssentos.daSala(sessao.getCapacidade());
        Map<String, String> tipos = new LinkedHashMap<>();
        for (String a : arranjo.cadeirante().split(",")) if (existentes.contains(a)) tipos.put(a, CADEIRANTE);
        for (String a : arranjo.acompanhante().split(",")) if (existentes.contains(a)) tipos.put(a, ACOMPANHANTE);
        return tipos;
    }

    /** O arranjo de cada sala do cinema, contando as que só aparecem nas sessões. */
    public Map<String, Arranjo> doCinema(Long cinemaId) {
        Set<String> salas = new LinkedHashSet<>(Sessao.SALAS);
        salas.addAll(new TreeSet<>(sessaoRepository.findSalas(cinemaId)));
        Map<String, Arranjo> arranjos = new LinkedHashMap<>();
        for (String sala : salas) arranjos.put(sala, arranjo(cinemaId, sala));
        return arranjos;
    }

    @Transactional
    public void salvar(Cinema cinema, String sala, String cadeirante, String acompanhante) {
        if (!doCinema(cinema.getId()).containsKey(sala)) throw new IllegalArgumentException("Sala não encontrada.");
        Set<String> cadeirantes = ler(cadeirante), acompanhantes = ler(acompanhante);
        for (String a : acompanhantes) {
            if (cadeirantes.contains(a)) {
                throw new IllegalArgumentException("A poltrona " + a + " está nos dois tipos de lugar. Deixe-a em um só.");
            }
        }
        SalaAcessivel registro = repository.findByCinemaIdAndSala(cinema.getId(), sala).orElseGet(SalaAcessivel::new);
        registro.setCinema(cinema);
        registro.setSala(sala);
        registro.setCadeirante(String.join(",", cadeirantes));
        registro.setAcompanhante(String.join(",", acompanhantes));
        repository.save(registro);
    }

    // Aceita "a5, A6" ou "A5 A6"
    private static Set<String> ler(String texto) {
        Set<String> existentes = MapaAssentos.daSala(100), lidos = new LinkedHashSet<>();
        for (String item : List.of(texto.toUpperCase().split("[,;\\s]+"))) {
            if (item.isEmpty()) continue;
            if (!existentes.contains(item)) {
                throw new IllegalArgumentException("A poltrona " + item + " não existe. Use de A1 a J10.");
            }
            lidos.add(item);
        }
        if (lidos.size() > 20) throw new IllegalArgumentException("São no máximo 20 lugares de cada tipo por sala.");
        return lidos;
    }
}
