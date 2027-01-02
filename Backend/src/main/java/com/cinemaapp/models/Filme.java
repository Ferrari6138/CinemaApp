package com.cinemaapp.models;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "filmes")
public class Filme {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String titulo;

    @Column(columnDefinition = "TEXT")
    private String descricao;

    private Integer ano;
    private Integer duracao; // em minutos
    private String classificacao;
    private String imagem;

    // id do filme no TMDB, usado pelo gestor automático para evitar reimportar o mesmo filme
    @Column(unique = true)
    private Long tmdbId;

    // "pt", "en"..., segundo o TMDB; null nos filmes cadastrados à mão
    @Column(length = 10)
    private String idiomaOriginal;

    // Controla se o filme aparece no catálogo público; o gestor automático só altera
    // isto para filmes que ele mesmo importou (tmdbId != null). Fica sem "nullable = false"
    // de proposito: e uma coluna nova numa tabela que ja tem linhas, e Hibernate ddl-auto=update
    // nao consegue adicionar NOT NULL sem DEFAULT numa tabela nao-vazia. Linhas antigas (null)
    // sao tratadas como "em cartaz" por isEmCartaz() abaixo.
    private Boolean emCartaz = true;

    @Column(precision = 10, scale = 2)
    private BigDecimal preco;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "filmes_generos",
        joinColumns = @JoinColumn(name = "filme_id"),
        inverseJoinColumns = @JoinColumn(name = "genero_id")
    )
    private List<Genero> generos = new ArrayList<>();

    @OneToMany(mappedBy = "filme", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @OrderBy("dataHora ASC")
    private List<Sessao> sessoes = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }

    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }

    public Integer getAno() { return ano; }
    public void setAno(Integer ano) { this.ano = ano; }

    public Integer getDuracao() { return duracao; }
    public void setDuracao(Integer duracao) { this.duracao = duracao; }

    public String getClassificacao() { return normalizarClassificacao(classificacao); }
    public void setClassificacao(String classificacao) { this.classificacao = normalizarClassificacao(classificacao); }

    // Formato único: "L", "10", "12", "14", "16" ou "18"; null quando não informada.
    // Aplicado também na leitura porque o banco pode ter "14+", "Livre" ou "" de versões antigas.
    public static String normalizarClassificacao(String valor) {
        if (valor == null || valor.isBlank()) return null;
        String limpo = valor.trim().toUpperCase().replace("+", "");
        // "A14" e "AL" são a forma usada na autoclassificação
        if (limpo.matches("A(L|\\d+)")) limpo = limpo.substring(1);
        return limpo.equals("LIVRE") ? "L" : limpo;
    }

    public String getImagem() { return imagem; }
    public void setImagem(String imagem) { this.imagem = imagem; }

    /** Endereço da capa: do TMDB ou enviada pelo administrador. Null quando o filme não tem capa. */
    public String getCapaUrl() {
        if (imagem == null || imagem.isBlank()) return null;
        return imagem.startsWith("http") ? imagem : "/uploads/" + imagem;
    }

    public String getIdiomaOriginal() { return idiomaOriginal; }
    public void setIdiomaOriginal(String idiomaOriginal) { this.idiomaOriginal = idiomaOriginal; }

    public Long getTmdbId() { return tmdbId; }
    public void setTmdbId(Long tmdbId) { this.tmdbId = tmdbId; }

    public Boolean getEmCartaz() { return emCartaz; }
    public void setEmCartaz(Boolean emCartaz) { this.emCartaz = emCartaz; }

    // null (filmes cadastrados antes deste campo existir) conta como "em cartaz"
    public boolean isEmCartaz() { return !Boolean.FALSE.equals(emCartaz); }

    public BigDecimal getPreco() { return preco; }
    public void setPreco(BigDecimal preco) { this.preco = preco; }

    public List<Genero> getGeneros() { return generos; }
    public void setGeneros(List<Genero> generos) { this.generos = generos; }

    public List<Sessao> getSessoes() { return sessoes; }
    public void setSessoes(List<Sessao> sessoes) { this.sessoes = sessoes; }

    public String getPrecoFormatado() {
        if (preco != null) {
            return String.format("%.2f", preco).replace(".", ",");
        }
        return "0,00";
    }

    public String getDuracaoFormatada() {
        if (duracao == null) return "";
        int horas = duracao / 60, minutos = duracao % 60;
        if (horas == 0) return minutos + "min";
        return horas + "h" + (minutos == 0 ? "" : " " + minutos + "min");
    }
}
