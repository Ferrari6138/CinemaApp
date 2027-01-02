package com.cinemaapp.models;

import jakarta.persistence.*;

/** Lugares para cadeirante e acompanhante de uma sala, quando a administração troca o arranjo padrão. */
@Entity
@Table(name = "salas_acessiveis", uniqueConstraints = @UniqueConstraint(columnNames = {"cinema_id", "sala"}))
public class SalaAcessivel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cinema_id", nullable = false)
    private Cinema cinema;

    @Column(nullable = false)
    private String sala;

    // "A5,A6"; vazio quando a sala não tem
    @Column(nullable = false)
    private String cadeirante = "";

    @Column(nullable = false)
    private String acompanhante = "";

    public Long getId() { return id; }

    public Cinema getCinema() { return cinema; }
    public void setCinema(Cinema cinema) { this.cinema = cinema; }

    public String getSala() { return sala; }
    public void setSala(String sala) { this.sala = sala; }

    public String getCadeirante() { return cadeirante; }
    public void setCadeirante(String cadeirante) { this.cadeirante = cadeirante; }

    public String getAcompanhante() { return acompanhante; }
    public void setAcompanhante(String acompanhante) { this.acompanhante = acompanhante; }
}
