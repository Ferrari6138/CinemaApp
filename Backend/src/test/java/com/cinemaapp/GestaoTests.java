package com.cinemaapp;

import com.cinemaapp.models.*;
import com.cinemaapp.repository.*;
import com.cinemaapp.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Vendas pausadas, edição com ingressos vendidos, gêneros, relatórios, busca de reservas e notas. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@WithMockUser(username = "admin@cinema.com", roles = "ADMIN")
class GestaoTests {

    @Autowired private MockMvc mvc;
    @Autowired private FilmeRepository filmes;
    @Autowired private SessaoRepository sessoes;
    @Autowired private CinemaRepository cinemas;
    @Autowired private ReservaRepository reservas;
    @Autowired private UsuarioRepository usuarios;
    @Autowired private GeneroRepository generos;
    @Autowired private AvaliacaoRepository avaliacoes;
    @Autowired private SessaoService sessaoService;
    @Autowired private ReservaService reservaService;
    @Autowired private GeneroService generoService;
    @Autowired private RelatorioService relatorioService;
    @Autowired private AvaliacaoService avaliacaoService;
    @Autowired private FilmeService filmeService;
    @Autowired private CinemaManagerService gestor;

    private Filme filme;
    private Cinema cinema;
    private Usuario pessoa;

    @BeforeEach
    void preparar() {
        filme = novoFilme("Filme " + UUID.randomUUID());
        cinema = cinemas.save(new Cinema("Cinema " + UUID.randomUUID(), null));
        pessoa = novaPessoa();
    }

    private Filme novoFilme(String titulo) {
        Filme f = new Filme();
        f.setTitulo(titulo);
        f.setDuracao(100);
        f.setPreco(new BigDecimal("20.00"));
        return filmes.save(f);
    }

    private Usuario novaPessoa() {
        return usuarios.save(new Usuario("Pessoa Teste", UUID.randomUUID() + "@example.com", "Senha12345"));
    }

    private Sessao sessao(LocalDateTime quando) {
        Sessao s = new Sessao();
        s.setFilme(filme);
        s.setCinema(cinema);
        s.setDataHora(quando);
        s.setSala("Sala 1");
        return sessoes.save(s);
    }

    private static LocalDateTime amanha() { return LocalDate.now().plusDays(1).atTime(20, 0); }

    private Reserva vendida(Sessao s, Usuario quem, String assentos, boolean entrou) {
        Reserva r = new Reserva();
        r.setUsuario(quem);
        r.setSessao(s);
        r.setAssentos(assentos);
        r.setQuantidade(assentos.split(",").length);
        r.setValorTotal(new BigDecimal("20.00").multiply(BigDecimal.valueOf(r.getQuantidade())));
        if (entrou) r.setEntradaEm(s.getDataHora());
        return reservas.save(r);
    }

    // ---------- usuários ----------

    @Test
    void listaDeUsuariosTemPaginas() throws Exception {
        String marca = "pag" + UUID.randomUUID();
        for (int i = 0; i < 27; i++) usuarios.save(new Usuario(String.format("%s %02d", marca, i), marca + i + "@example.com", "Senha12345"));
        mvc.perform(get("/admin/usuarios").param("busca", marca)).andExpect(status().isOk())
                .andExpect(content().string(containsString(marca + " 24"))).andExpect(content().string(not(containsString(marca + " 25"))))
                .andExpect(content().string(containsString("Página 1 de 2, 27 usuários")));
        mvc.perform(get("/admin/usuarios").param("busca", marca).param("pagina", "2"))
                .andExpect(content().string(containsString(marca + " 26"))).andExpect(content().string(not(containsString(marca + " 24"))));
    }

    // ---------- sessões ----------

    @Test
    void pausarVendasBloqueiaCompraMasMantemOIngresso() throws Exception {
        Sessao s = sessao(amanha());
        Reserva r = vendida(s, pessoa, "A1,A2", false);
        mvc.perform(post("/sessoes/" + s.getId() + "/vendas").param("abertas", "false").with(csrf()))
                .andExpect(flash().attribute("success", containsString("continua com o lugar garantido")));

        assertThatThrownBy(() -> reservaService.criarReserva(s.getId(), "B1", pessoa.getEmail()))
                .hasMessageContaining("não está mais disponível");
        assertThat(reservaService.comIngresso(r.getId()).getCodigoIngresso()).isNotNull();

        mvc.perform(post("/sessoes/" + s.getId() + "/vendas").param("abertas", "true").with(csrf()))
                .andExpect(flash().attribute("success", "Vendas reabertas."));
        assertThat(reservaService.criarReserva(s.getId(), "B1", pessoa.getEmail()).getId()).isNotNull();
    }

    @Test
    void salaPausadaSoFicaLivreSeNinguemComprou() {
        Sessao vazia = sessao(amanha());
        sessaoService.mudarVendas(vazia.getId(), false);
        Sessao outra = sessao(amanha());
        assertThat(sessaoService.buscarConflito(outra)).isEmpty();
        assertThatThrownBy(() -> sessaoService.mudarVendas(vazia.getId(), true)).hasMessageContaining("Mude a sala ou o horário");

        vendida(vazia, pessoa, "A1", false);
        assertThat(sessaoService.buscarConflito(outra)).map(Sessao::getId).contains(vazia.getId());
        sessaoService.deleteById(outra.getId()); // o banco é o mesmo para todos os testes, e AdminTests procura conflitos nele
    }

    @Test
    void gestorNaoPoeOutraSessaoNoLugarDaPausada() {
        for (int dia = 1; dia <= 3; dia++) sessao(LocalDate.now().plusDays(dia).atTime(14, 0));
        Sessao pausada = sessoes.findFuturasByFilmeId(filme.getId(), LocalDateTime.now()).getFirst();
        sessaoService.mudarVendas(pausada.getId(), false);
        gestor.gerarSessoesFuturas();
        assertThat(sessoes.findFuturasByFilmeId(filme.getId(), LocalDateTime.now())).hasSize(2);

        // outro filme também não pega o horário guardado
        Filme outro = novoFilme("Outro " + UUID.randomUUID());
        gestor.gerarSessoesFuturas();
        assertThat(sessoes.findFuturasByFilmeId(outro.getId(), LocalDateTime.now())).hasSize(3)
                .noneMatch(s -> s.getCinema().getId().equals(cinema.getId()) && s.getSala().equals("Sala 1")
                        && s.getDataHora().toLocalDate().equals(pausada.getDataHora().toLocalDate()) && s.getDataHora().getHour() == 14)
                .as("sem saber o idioma do filme, o áudio fica não informado").allMatch(s -> s.getAudio() == null);
        sessaoService.mudarVendas(pausada.getId(), true);
    }

    @Test
    void sessaoPassadaComVendasFicaNoHistorico() {
        Sessao s = sessao(LocalDateTime.now().minusDays(1));
        vendida(s, pessoa, "A1", false);
        assertThatThrownBy(() -> sessaoService.deleteById(s.getId())).hasMessageContaining("fica no histórico")
                .hasMessageNotContaining("Cancele");
    }

    @Test
    void relatorioSeparaFilmesComOMesmoTitulo() {
        filme.setAno(1922);
        filmes.save(filme);
        vendida(sessao(amanha()), pessoa, "A1", false);
        String titulo = filme.getTitulo();
        filme = novoFilme(titulo);
        filme.setAno(2024);
        filmes.save(filme);
        vendida(sessao(amanha().plusDays(1)), pessoa, "A1,A2", false);
        LocalDate hoje = LocalDate.now();
        assertThat(relatorioService.montar(hoje, hoje.plusDays(3), cinema.getId()).filmes())
                .extracting(RelatorioService.Soma::nome).containsExactly(titulo + " (2024)", titulo + " (1922)");
    }

    @Test
    void naoReabreSessaoQueJaComecou() {
        Sessao s = sessao(LocalDateTime.now().minusHours(1));
        sessaoService.mudarVendas(s.getId(), false);
        assertThatThrownBy(() -> sessaoService.mudarVendas(s.getId(), true)).hasMessageContaining("já começou");
    }

    @Test
    void editarSessaoNaoSomeComLugarVendido() throws Exception {
        Sessao s = sessao(amanha());
        vendida(s, pessoa, "J10", false);
        String[] nomes = {"cinemaId", "dataHora", "sala"};
        String[] valores = {cinema.getId().toString(), "2099-01-01T20:00", "Sala 2"};
        var envio = post("/sessoes/editar/" + s.getId()).with(csrf());
        for (int i = 0; i < nomes.length; i++) envio.param(nomes[i], valores[i]);
        mvc.perform(envio.param("capacidade", "50")).andExpect(status().isOk()).andExpect(content().string(containsString("J10")));
        assertThat(sessoes.findById(s.getId()).orElseThrow().getSala()).isEqualTo("Sala 1");

        var certo = post("/sessoes/editar/" + s.getId()).with(csrf());
        for (int i = 0; i < nomes.length; i++) certo.param(nomes[i], valores[i]);
        mvc.perform(certo.param("capacidade", "100")).andExpect(flash().attribute("success", containsString("1 reserva(s)")));
        assertThat(sessoes.findById(s.getId()).orElseThrow().getSala()).isEqualTo("Sala 2");
    }

    @Test
    void recusaSalaECapacidadeForaDaLista() throws Exception {
        for (String[] caso : new String[][]{{"Sala 1", "5000"}, {"Sala 1", "0"}, {"Porão", "100"}}) {
            mvc.perform(post("/sessoes/nova/" + filme.getId()).with(csrf()).param("cinemaId", cinema.getId().toString())
                            .param("dataHora", "2099-01-01T20:00").param("sala", caso[0]).param("capacidade", caso[1]))
                    .andExpect(status().isOk()).andExpect(content().string(containsString("Escolha uma sala da lista")));
        }
        assertThat(sessaoService.findFuturasByFilme(filme.getId())).isEmpty();
    }

    @Test
    void naoCancelaDepoisQueASessaoComeca() {
        Reserva r = vendida(sessao(LocalDateTime.now().minusMinutes(5)), pessoa, "A1", false);
        assertThatThrownBy(() -> reservaService.cancelarReserva(r.getId())).hasMessageContaining("já começou");
    }

    @Test
    void precoInvalidoNaoDeixaOFilmeDeGraca() throws Exception {
        for (String preco : List.of("abc", "", "-5", "1.234,50", "1e9")) {
            mvc.perform(multipart("/filmes/editar/" + filme.getId()).file("file", new byte[0]).with(csrf())
                            .param("titulo", "Outro").param("preco", preco))
                    .andExpect(flash().attribute("error", containsString("Preço inválido")));
        }
        assertThat(filmes.findById(filme.getId()).orElseThrow().getPreco()).isEqualByComparingTo("20.00");
    }

    // ---------- gêneros ----------

    private Genero genero(String nome) { return generos.save(new Genero(nome + " " + UUID.randomUUID().toString().substring(0, 8))); }

    @Test
    void juntarGenerosNaoPerdeNemRepeteFilme() {
        Genero a = genero("A"), b = genero("B");
        Filme outro = novoFilme("Com os dois");
        filme.setGeneros(List.of(a));
        outro.setGeneros(List.of(a, b));
        filmes.saveAll(List.of(filme, outro));

        assertThatThrownBy(() -> generoService.excluir(a.getId())).hasMessageContaining("2 filme(s)");
        assertThat(generoService.juntar(a.getId(), b.getId())).isEqualTo(2);

        assertThat(generos.findById(a.getId())).isEmpty();
        assertThat(filmes.findById(filme.getId()).orElseThrow().getGeneros()).containsExactly(b);
        assertThat(filmes.findById(outro.getId()).orElseThrow().getGeneros()).containsExactly(b);
        assertThat(generoService.comTotais()).containsEntry(b, 2L);
    }

    @Test
    void generoNaoAceitaNomeRepetidoNemVazio() throws Exception {
        Genero a = genero("Terror"), b = genero("Suspense");
        mvc.perform(post("/admin/generos").param("nome", "  " + a.getNome().toUpperCase() + " ").with(csrf()))
                .andExpect(flash().attribute("error", containsString("Já existe")));
        mvc.perform(post("/admin/generos/" + b.getId()).param("nome", "   ").with(csrf())).andExpect(flash().attributeExists("error"));
        mvc.perform(post("/admin/generos/" + a.getId()).param("nome", a.getNome().toUpperCase()).with(csrf()))
                .andExpect(flash().attribute("success", "Gênero renomeado."));
        mvc.perform(post("/admin/generos/" + b.getId() + "/deletar").with(csrf())).andExpect(flash().attribute("success", "Gênero excluído."));
        mvc.perform(get("/admin/generos")).andExpect(status().isOk()).andExpect(content().string(containsString("Juntar gêneros")));
    }

    // ---------- relatórios ----------

    @Test
    void relatorioSomaSoOQueFoiPagoNoPeriodo() throws Exception {
        LocalDate ontem = LocalDate.now().minusDays(1);
        Sessao s = sessao(ontem.atTime(20, 0)), forEra = sessao(ontem.minusDays(60).atTime(20, 0)), pausada = sessao(ontem.atTime(10, 0));
        sessaoService.mudarVendas(pausada.getId(), false);
        vendida(s, pessoa, "A1,A2,A3", true);
        vendida(s, novaPessoa(), "B1", false);
        vendida(forEra, pessoa, "A1", true);
        Reserva cancelada = vendida(s, pessoa, "C1", false);
        cancelada.setStatus("CANCELADA");
        reservas.save(cancelada);

        var r = relatorioService.montar(ontem, LocalDate.now(), cinema.getId());
        assertThat(r.total().sessoes()).isEqualTo(1);
        assertThat(r.total().ingressos()).isEqualTo(4);
        assertThat(r.total().getReceitaFormatada()).isEqualTo("R$ 80,00");
        assertThat(r.total().getOcupacao()).isEqualTo("4,0%");
        assertThat(r.comparecimento()).isEqualTo("75,0%");
        assertThat(r.filmes()).extracting(RelatorioService.Soma::nome).containsExactly(filme.getTitulo());
        assertThat(r.horarios()).extracting(PainelService.Barra::rotulo).containsExactly("20h");

        mvc.perform(get("/admin/relatorios")).andExpect(status().isOk()).andExpect(content().string(containsString("Ocupação por horário")));
        mvc.perform(get("/admin/relatorios").param("de", "2026-02-01").param("ate", "2026-01-01")).andExpect(status().isOk())
                .andExpect(content().string(containsString("A data final precisa")));
        mvc.perform(get("/admin/relatorios/planilha").param("de", "2020-01-01").param("ate", "2026-01-01")).andExpect(status().isBadRequest());
    }

    @Test
    void planilhaNaoExecutaFormulaVindaDoTitulo() throws Exception {
        filme.setTitulo("=HYPERLINK(\"http://x\");1");
        filmes.save(filme);
        LocalDate dia = LocalDate.now().minusDays(3);
        vendida(sessao(dia.atTime(20, 0)), pessoa, "A1", true);
        mvc.perform(get("/admin/relatorios/planilha").param("de", dia.toString()).param("ate", dia.toString()).param("cinemaId", cinema.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString(".csv")))
                .andExpect(content().string(containsString("20:00;\"'=HYPERLINK(\"\"http://x\"\");1\";")))
                .andExpect(content().string(containsString(";100;1;1;20,00")));
    }

    // ---------- reservas ----------

    @Test
    void buscaFiltraEDivideAsReservasEmPaginas() throws Exception {
        Sessao s = sessao(amanha());
        for (int i = 1; i <= 30; i++) vendida(s, pessoa, "A" + (i % 10 + 1), i > 28);
        String email = pessoa.getEmail().toUpperCase();
        assertThat(reservaService.buscar(email, "", 1).getContent()).hasSize(25);
        assertThat(reservaService.buscar(email, "", 2).getContent()).hasSize(5);
        assertThat(reservaService.buscar(email, "utilizada", 1).getTotalElements()).isEqualTo(2);
        assertThat(reservaService.buscar(filme.getTitulo(), "confirmada", 1).getTotalElements()).isEqualTo(28);
        assertThat(reservaService.buscar("%", "", 1).getTotalElements()).isZero();

        mvc.perform(get("/admin/reservas").param("busca", email)).andExpect(content().string(containsString("Página 1 de 2, 30 reservas")));
        mvc.perform(get("/admin/reservas").param("busca", "ninguém assim").param("pagina", "-3")).andExpect(content().string(containsString("Nenhuma reserva encontrada")));
    }

    // ---------- notas ----------

    @Test
    void soQuemAssistiuDaNota() throws Exception {
        Sessao passada = sessao(LocalDateTime.now().minusDays(1));
        Reserva foi = vendida(passada, pessoa, "A1", true), faltou = vendida(passada, novaPessoa(), "A2", false);
        Reserva vaiAinda = vendida(sessao(amanha()), pessoa, "A1", false);

        assertThatThrownBy(() -> avaliacaoService.avaliar(faltou.getId(), faltou.getUsuario().getEmail(), 5)).hasMessageContaining("quem usou o ingresso");
        assertThatThrownBy(() -> avaliacaoService.avaliar(vaiAinda.getId(), pessoa.getEmail(), 5)).hasMessageContaining("depois da sessão");
        assertThatThrownBy(() -> avaliacaoService.avaliar(foi.getId(), "admin@cinema.com", 1)).hasMessageContaining("não encontrada");
        assertThatThrownBy(() -> avaliacaoService.avaliar(foi.getId(), pessoa.getEmail(), 6)).hasMessageContaining("1 a 5");

        var cliente = user(pessoa.getEmail()).roles("USER");
        mvc.perform(post("/reservas/" + foi.getId() + "/nota").param("nota", "2").with(cliente).with(csrf())).andExpect(flash().attributeExists("success"));
        mvc.perform(post("/reservas/" + foi.getId() + "/nota").param("nota", "4").with(cliente).with(csrf())).andExpect(flash().attributeExists("success"));
        assertThat(avaliacaoService.medias().get(filme.getId())).isEqualTo(new AvaliacaoService.Media("4,0", 1));

        mvc.perform(get("/reservas/minhas").with(cliente)).andExpect(content().string(containsString("Já passaram"))).andExpect(content().string(containsString("Tirar nota")));
        mvc.perform(get("/filmes/" + filme.getId())).andExpect(content().string(containsString("nota de quem assistiu aqui")));

        mvc.perform(post("/reservas/" + foi.getId() + "/nota").param("nota", "0").with(cliente).with(csrf()));
        assertThat(avaliacoes.findByUsuarioId(pessoa.getId())).isEmpty();
    }

    @Test
    void excluirFilmeLevaAsNotas() {
        Reserva r = vendida(sessao(LocalDateTime.now().minusDays(1)), pessoa, "A1", true);
        avaliacaoService.avaliar(r.getId(), pessoa.getEmail(), 5);
        r.setStatus("CANCELADA");
        reservas.save(r);
        filmeService.deleteById(filme.getId());
        assertThat(avaliacoes.findByUsuarioId(pessoa.getId())).isEmpty();
    }

    // ---------- permissões ----------

    @Test
    @WithMockUser(username = "cliente@cinema.com")
    void clienteNaoChegaNaGestao() throws Exception {
        for (String url : List.of("/admin/generos", "/admin/relatorios", "/admin/relatorios/planilha?de=2026-01-01&ate=2026-01-02", "/admin/reservas")) {
            mvc.perform(get(url)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/sessoes/1/vendas").param("abertas", "false").with(csrf())).andExpect(status().isForbidden());
        for (String url : List.of("/sw.js", "/manifest.json", "/sem-internet.html")) mvc.perform(get(url)).andExpect(status().isOk());
        mvc.perform(get("/filmes")).andExpect(content().string(not(containsString("/admin/relatorios"))));
    }
}
