package com.cinemaapp.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Nota de 1 a 5 de quem viu o filme. O banco aceita uma por pessoa e filme. */
@Entity
@Table(name = "avaliacoes")
public class Avaliacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long filmeId;

    @Column(nullable = false)
    private Long usuarioId;

    @Column(nullable = false)
    private Integer nota;

    @Column(nullable = false)
    private LocalDateTime feitaEm;

    public Avaliacao() {}

    public Avaliacao(Long filmeId, Long usuarioId) {
        this.filmeId = filmeId;
        this.usuarioId = usuarioId;
    }

    public Long getId() { return id; }
    public Long getFilmeId() { return filmeId; }
    public Long getUsuarioId() { return usuarioId; }
    public Integer getNota() { return nota; }

    public void setNota(int nota) {
        this.nota = nota;
        this.feitaEm = LocalDateTime.now();
    }
}
