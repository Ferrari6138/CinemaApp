package com.cinemaapp.service;

import java.security.SecureRandom;

/** Código do ingresso no formato XXXX-XXXX-XXXX, sem letras e números que se confundem. */
final class CodigoIngresso {

    private static final String ALFABETO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SORTEIO = new SecureRandom();

    private CodigoIngresso() {}

    static String novo() {
        StringBuilder codigo = new StringBuilder();
        for (int i = 0; i < 12; i++) codigo.append(ALFABETO.charAt(SORTEIO.nextInt(ALFABETO.length())));
        return formatar(codigo.toString());
    }

    /** Aceita o código digitado em minúsculas, com espaços ou sem os hífens. */
    static String normalizar(String digitado) {
        String limpo = digitado == null ? "" : digitado.toUpperCase().replaceAll("[^A-Z0-9]", "");
        return limpo.length() == 12 ? formatar(limpo) : limpo;
    }

    private static String formatar(String c) {
        return c.substring(0, 4) + "-" + c.substring(4, 8) + "-" + c.substring(8);
    }
}
