package com.cinemaapp.security;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Freia tentativas de adivinhar senhas: depois de {@value #MAXIMO} erros, a mesma origem espera
 * antes de tentar aquela conta de novo. A chave inclui o endereço de quem tenta, para que
 * ninguém consiga trancar a conta de outra pessoa errando a senha dela de propósito.
 */
@Component
public class LimiteDeLogin {

    static final int MAXIMO = 5;
    static final Duration ESPERA = Duration.ofMinutes(10);
    private static final int LIMITE_DE_REGISTROS = 10_000;

    private record Erros(int total, Instant ate) {}

    private final Map<String, Erros> erros = new ConcurrentHashMap<>();

    private static String chave(String email, String origem) {
        return origem + "|" + (email == null ? "" : email.trim().toLowerCase());
    }

    public boolean bloqueado(String email, String origem) {
        Erros e = erros.get(chave(email, origem));
        return e != null && e.total() >= MAXIMO && e.ate().isAfter(Instant.now());
    }

    public void registrarErro(String email, String origem) {
        Instant agora = Instant.now();
        if (erros.size() >= LIMITE_DE_REGISTROS) erros.values().removeIf(e -> e.ate().isBefore(agora));
        if (erros.size() >= LIMITE_DE_REGISTROS) erros.clear(); // memória limitada mesmo sob ataque
        erros.merge(chave(email, origem), new Erros(1, agora.plus(ESPERA)),
                (antes, novo) -> antes.ate().isBefore(agora) ? novo : new Erros(antes.total() + 1, novo.ate()));
    }

    public void registrarAcerto(String email, String origem) {
        erros.remove(chave(email, origem));
    }
}
