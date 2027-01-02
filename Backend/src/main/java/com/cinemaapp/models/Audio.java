package com.cinemaapp.models;

/** Como o filme é ouvido em uma sessão. */
public enum Audio {
    DUBLADO("Dublado"), LEGENDADO("Legendado"), ORIGINAL("Áudio original");

    private final String nome;

    Audio(String nome) { this.nome = nome; }

    public String getNome() { return nome; }
}
