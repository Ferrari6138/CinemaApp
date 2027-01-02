package com.cinemaapp.models;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Filme que ainda vai estrear no Brasil. Só informa: não tem preço nem sessões. */
@Entity
@Table(name = "lancamentos")
public class Lancamento {

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.of("pt", "BR"));

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long tmdbId;

    @Column(nullable = false)
    private String titulo;

    @Column(columnDefinition = "TEXT")
    private String sinopse;

    private String imagem;

    @Column(nullable = false)
    private LocalDate estreia;

    public Long getId() { return id; }

    public Long getTmdbId() { return tmdbId; }
    public void setTmdbId(Long tmdbId) { this.tmdbId = tmdbId; }

    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }

    public String getSinopse() { return sinopse; }
    public void setSinopse(String sinopse) { this.sinopse = sinopse; }

    public String getImagem() { return imagem; }
    public void setImagem(String imagem) { this.imagem = imagem; }

    public LocalDate getEstreia() { return estreia; }
    public void setEstreia(LocalDate estreia) { this.estreia = estreia; }

    /** O mesmo nome que Filme usa, para o cartaz de fragments/partes servir aos dois. */
    public String getCapaUrl() { return imagem; }

    /** "7 de janeiro" */
    public String getEstreiaPorExtenso() { return estreia.format(DIA); }
}
