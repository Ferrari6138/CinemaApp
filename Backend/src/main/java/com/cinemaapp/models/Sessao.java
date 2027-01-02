package com.cinemaapp.models;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.List;

@Entity
@Table(name = "sessoes")
public class Sessao {

    /** Salas oferecidas no cadastro de sessões. */
    public static final List<String> SALAS = List.of("Sala 1", "Sala 2", "Sala 3", "Sala 4", "Sala VIP", "IMAX", "3D");

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("EEE dd/MM", Locale.of("pt", "BR"));
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "filme_id", nullable = false)
    private Filme filme;

    // Sem "nullable = false": coluna nova numa tabela que já tem sessões sem cinema
    // definido. Sessões antigas ficam com cinema null até o backfill do DataInitializer.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cinema_id")
    private Cinema cinema;

    @Column(nullable = false)
    private LocalDateTime dataHora;

    @Column(nullable = false)
    private String sala;

    @Column(nullable = false)
    private Integer capacidade = 100;

    @Column(nullable = false)
    private Boolean ativa = true;

    // a administração pausou as vendas: o gestor automático não põe outra sessão no lugar
    @Column(nullable = false)
    private boolean pausada;

    // null nas sessões criadas antes deste campo, até a administração informar
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Audio audio;

    @OneToMany(mappedBy = "sessao", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<Reserva> reservas;

    public Sessao() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Filme getFilme() { return filme; }
    public void setFilme(Filme filme) { this.filme = filme; }

    public Cinema getCinema() { return cinema; }
    public void setCinema(Cinema cinema) { this.cinema = cinema; }

    public LocalDateTime getDataHora() { return dataHora; }
    public void setDataHora(LocalDateTime dataHora) { this.dataHora = dataHora; }

    public String getSala() { return sala; }
    public void setSala(String sala) { this.sala = sala; }

    public Integer getCapacidade() { return capacidade; }
    public void setCapacidade(Integer capacidade) { this.capacidade = capacidade; }

    public Boolean getAtiva() { return ativa; }
    public void setAtiva(Boolean ativa) { this.ativa = ativa; }

    public boolean isPausada() { return pausada; }
    public void setPausada(boolean pausada) { this.pausada = pausada; }

    public Audio getAudio() { return audio; }
    public void setAudio(Audio audio) { this.audio = audio; }

    // Filmes sem duração cadastrada contam como 2 horas
    public LocalDateTime getTermino() {
        Integer duracao = filme.getDuracao();
        return dataHora.plusMinutes(duracao != null && duracao > 0 ? duracao : 120);
    }

    /** "qui 31/12" */
    public String getDiaCurto() {
        return dataHora.format(DIA).replace(".", "");
    }

    /** "14:00" */
    public String getHora() {
        return dataHora.format(HORA);
    }

    public boolean isAbertaParaReserva() {
        return Boolean.TRUE.equals(ativa) && dataHora.isAfter(LocalDateTime.now());
    }

    public List<Reserva> getReservas() { return reservas; }
    public void setReservas(List<Reserva> reservas) { this.reservas = reservas; }
}
