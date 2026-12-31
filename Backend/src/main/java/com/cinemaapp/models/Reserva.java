package com.cinemaapp.models;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.Collectors;

@Entity
@Table(name = "reservas")
public class Reserva {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sessao_id", nullable = false)
    private Sessao sessao;

    @Column(nullable = false)
    private LocalDateTime dataReserva;

    @Column(nullable = false)
    private Integer quantidade;

    // Assentos selecionados: "A1,A2,B5"
    @Column(columnDefinition = "TEXT")
    private String assentos;

    @Column(nullable = false)
    private String status = "CONFIRMADA"; // PENDENTE, CONFIRMADA, EXPIRADA, CANCELADA, FINALIZADA

    // As quatro colunas abaixo aceitam null: são novas numa tabela que já tem linhas

    // Até quando os assentos de uma reserva PENDENTE ficam guardados à espera do pagamento
    private LocalDateTime expiraEm;

    private LocalDateTime pagoEm;

    @Column(unique = true, length = 20)
    private String codigoIngresso;

    // Quando o ingresso foi usado na entrada do cinema
    private LocalDateTime entradaEm;

    @Column(precision = 10, scale = 2)
    private BigDecimal valorTotal;

    public Reserva() {
        this.dataReserva = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Usuario getUsuario() { return usuario; }
    public void setUsuario(Usuario usuario) { this.usuario = usuario; }

    public Sessao getSessao() { return sessao; }
    public void setSessao(Sessao sessao) { this.sessao = sessao; }

    public LocalDateTime getDataReserva() { return dataReserva; }
    public void setDataReserva(LocalDateTime dataReserva) { this.dataReserva = dataReserva; }

    public Integer getQuantidade() { return quantidade; }
    public void setQuantidade(Integer quantidade) { this.quantidade = quantidade; }

    public String getAssentos() { return assentos; }
    public void setAssentos(String assentos) { this.assentos = assentos; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    /** "F6, F7", na ordem do mapa */
    public String getPoltronas() {
        if (assentos == null || assentos.isBlank()) return "";
        return Arrays.stream(assentos.split(","))
                .sorted(Comparator.comparing((String a) -> a.charAt(0)).thenComparing(a -> Integer.valueOf(a.substring(1))))
                .collect(Collectors.joining(", "));
    }

    public LocalDateTime getExpiraEm() { return expiraEm; }
    public void setExpiraEm(LocalDateTime expiraEm) { this.expiraEm = expiraEm; }

    public LocalDateTime getPagoEm() { return pagoEm; }
    public void setPagoEm(LocalDateTime pagoEm) { this.pagoEm = pagoEm; }

    public String getCodigoIngresso() { return codigoIngresso; }
    public void setCodigoIngresso(String codigoIngresso) { this.codigoIngresso = codigoIngresso; }

    public LocalDateTime getEntradaEm() { return entradaEm; }
    public void setEntradaEm(LocalDateTime entradaEm) { this.entradaEm = entradaEm; }

    public boolean isConfirmada() { return "CONFIRMADA".equals(status); }

    public boolean isAguardandoPagamento() {
        return "PENDENTE".equals(status) && expiraEm != null && expiraEm.isAfter(LocalDateTime.now());
    }

    public boolean isCancelavel() {
        return isAguardandoPagamento()
                || (isConfirmada() && entradaEm == null && sessao.getDataHora().isAfter(LocalDateTime.now()));
    }

    /** A sessão já terminou. */
    public boolean isPassada() { return !sessao.getTermino().isAfter(LocalDateTime.now()); }

    /** A pessoa entrou e a sessão já terminou. */
    public boolean isAssistida() { return isConfirmada() && entradaEm != null && isPassada(); }

    /** Texto para as telas; uma reserva vencida aparece assim mesmo antes da limpeza periódica. */
    public String getSituacao() {
        return switch (status) {
            case "PENDENTE" -> isAguardandoPagamento() ? "Aguardando pagamento" : "Expirada";
            case "CONFIRMADA" -> entradaEm != null ? "Utilizada" : "Confirmada";
            case "EXPIRADA" -> "Expirada";
            case "CANCELADA" -> "Cancelada";
            default -> "Finalizada";
        };
    }

    public String getClasseSituacao() {
        return switch (getSituacao()) {
            case "Confirmada" -> "selo ok";
            case "Aguardando pagamento" -> "selo espera";
            case "Cancelada" -> "selo nao";
            default -> "selo fim";
        };
    }

    public BigDecimal getValorTotal() { return valorTotal; }
    public void setValorTotal(BigDecimal valorTotal) { this.valorTotal = valorTotal; }

    public String getValorTotalFormatado() {
        if (valorTotal != null) {
            return String.format("%.2f", valorTotal).replace(".", ",");
        }
        return "0,00";
    }
}
