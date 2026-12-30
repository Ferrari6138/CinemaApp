package com.cinemaapp.service;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Assentos que existem em uma sala: fileiras A a J com 10 lugares, preenchidas em
 * ordem até a capacidade (uma sala de 80 lugares vai de A1 a H10).
 */
public final class MapaAssentos {

    private static final String FILEIRAS = "ABCDEFGHIJ";
    private static final int ASSENTOS_POR_FILEIRA = 10;

    private MapaAssentos() {}

    public static Set<String> daSala(int capacidade) {
        Set<String> assentos = new LinkedHashSet<>();
        int total = Math.min(capacidade, FILEIRAS.length() * ASSENTOS_POR_FILEIRA);
        for (int i = 0; i < total; i++) {
            assentos.add("" + FILEIRAS.charAt(i / ASSENTOS_POR_FILEIRA) + (i % ASSENTOS_POR_FILEIRA + 1));
        }
        return assentos;
    }
}
