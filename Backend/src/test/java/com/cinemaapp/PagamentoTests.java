package com.cinemaapp;

import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.SessaoService;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PagamentoTests {

    private static final String CLIENTE = "cliente@cinema.com";
    private static final String ADMIN = "admin@cinema.com";

    @Autowired private MockMvc mvc;
    @Autowired private ReservaService reservaService;
    @Autowired private SessaoService sessaoService;
    @Autowired private ReservaRepository reservaRepository;
    @Autowired private SessaoRepository sessaoRepository;
    @Autowired private FilmeRepository filmeRepository;

    @Autowired private TransactionTemplate transacao;

    private Long sessaoId;

    @BeforeEach
    void novaSessao() {
        Filme filme = new Filme();
        filme.setTitulo("Filme do pagamento");
        filme.setPreco(new BigDecimal("20.00"));
        Sessao s = new Sessao();
        s.setFilme(filmeRepository.save(filme));
        s.setDataHora(LocalDateTime.now().plusDays(1));
        s.setSala("Sala do pagamento");
        sessaoId = sessaoRepository.save(s).getId();
    }

    private Reserva ler(Reserva r) {
        return reservaRepository.findCompletaById(r.getId()).orElseThrow();
    }

    private Reserva paga(String assentos) {
        Reserva r = reservaService.criarReserva(sessaoId, assentos, CLIENTE);
        reservaService.confirmarPagamento(r.getId());
        return ler(r);
    }

    private void vencer(Reserva r) {
        Reserva atual = ler(r);
        atual.setExpiraEm(LocalDateTime.now().minusSeconds(1));
        reservaRepository.save(atual);
    }

    @Test
    void reservaSeguraOsAssentosESoViraReceitaDepoisDePaga() {
        BigDecimal antes = reservaService.sumReceita();
        Reserva r = reservaService.criarReserva(sessaoId, "A1,A2", CLIENTE);

        assertThat(r.isAguardandoPagamento()).isTrue();
        assertThat(sessaoService.getAssentosOcupados(sessaoId)).containsExactlyInAnyOrder("A1", "A2");
        assertThat(reservaService.sumReceita()).isEqualByComparingTo(antes);

        reservaService.confirmarPagamento(r.getId());
        String codigo = ler(r).getCodigoIngresso();
        reservaService.confirmarPagamento(r.getId()); // repetir não troca o ingresso

        assertThat(codigo).matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}");
        assertThat(ler(r).getCodigoIngresso()).isEqualTo(codigo);
        assertThat(reservaService.sumReceita()).isEqualByComparingTo(antes.add(new BigDecimal("40.00")));
    }

    @Test
    void reservaVencidaLiberaOsAssentosENaoPodeSerPaga() {
        Reserva r = reservaService.criarReserva(sessaoId, "B1", CLIENTE);
        vencer(r);

        assertThat(sessaoService.getAssentosOcupados(sessaoId)).isEmpty();
        assertThat(sessaoService.getAssentosDisponiveis(sessaoId)).isEqualTo(100);
        assertThatThrownBy(() -> reservaService.confirmarPagamento(r.getId())).hasMessageContaining("prazo");

        reservaService.criarReserva(sessaoId, "B1", ADMIN);
        reservaService.marcarExpiradas();
        assertThat(ler(r).getStatus()).isEqualTo("EXPIRADA");
    }

    @Test
    void escolherDeNovoSubstituiATentativaNaoPaga() {
        Reserva primeira = reservaService.criarReserva(sessaoId, "C1,C2", CLIENTE);
        reservaService.criarReserva(sessaoId, "C2,C3", CLIENTE);

        assertThat(ler(primeira).getStatus()).isEqualTo("CANCELADA");
        assertThat(sessaoService.getAssentosOcupados(sessaoId)).containsExactlyInAnyOrder("C2", "C3");
    }

    @Test
    void pagamentoNaoReviveReservaCanceladaEmOutraAba() {
        Reserva r = reservaService.criarReserva(sessaoId, "D1", CLIENTE);
        assertThatThrownBy(() -> transacao.executeWithoutResult(t -> {
            assertThat(ler(r).isAguardandoPagamento()).isTrue(); // a tela carregou a reserva...
            CompletableFuture.runAsync(() -> reservaService.cancelarReserva(r.getId())).join(); // ...e ela mudou
            reservaService.confirmarPagamento(r.getId());
        })).hasMessageContaining("prazo");
        assertThat(ler(r).getStatus()).isEqualTo("CANCELADA");
    }

    @Test
    void ingressoSoEntraUmaVezMesmoComLeiturasSimultaneas() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            for (int i = 1; i <= 5; i++) {
                String codigo = paga("E" + i).getCodigoIngresso();
                Callable<Void> entrada = () -> { reservaService.registrarEntrada(codigo); return null; };
                assertThat(sucessos(pool, List.of(entrada, entrada, entrada, entrada))).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private int sucessos(ExecutorService pool, List<Callable<Void>> tarefas) throws InterruptedException {
        List<Future<Void>> resultados = new ArrayList<>(pool.invokeAll(tarefas));
        int total = 0;
        for (Future<Void> f : resultados) {
            try {
                f.get();
                total++;
            } catch (ExecutionException e) {
                assertThat(e.getCause()).hasMessageContaining("já foi usado");
            }
        }
        return total;
    }

    @Test
    void ingressoUsadoNaoPodeSerCanceladoECanceladoNaoEntra() {
        Reserva usado = paga("F1");
        reservaService.registrarEntrada(usado.getCodigoIngresso().toLowerCase().replace("-", " "));
        assertThatThrownBy(() -> reservaService.cancelarReserva(usado.getId())).hasMessageContaining("já foi usado");

        Reserva cancelado = paga("F2");
        reservaService.cancelarReserva(cancelado.getId());
        assertThatThrownBy(() -> reservaService.registrarEntrada(cancelado.getCodigoIngresso()))
                .hasMessageContaining("cancelado");
    }

    @Test
    void reservaAntigaSemCodigoGanhaIngresso() {
        Reserva antiga = paga("G1");
        antiga.setCodigoIngresso(null);
        reservaRepository.save(antiga);

        String codigo = reservaService.comIngresso(antiga.getId()).getCodigoIngresso();
        assertThat(codigo).isNotNull();
        assertThat(ler(antiga).getCodigoIngresso()).isEqualTo(codigo);
    }

    @Test
    @WithMockUser(username = CLIENTE)
    void compraPelasTelas() throws Exception {
        String url = mvc.perform(post("/reservas/nova").with(csrf())
                        .param("sessaoId", sessaoId.toString()).param("assentos", "H1"))
                .andReturn().getResponse().getRedirectedUrl();
        String base = url.replace("/pagamento", "");

        mvc.perform(get(url).with(csrf())).andExpect(status().isOk())
                .andExpect(content().string(containsString("Nenhum valor é cobrado")))
                .andExpect(content().string(containsString("<svg")));
        mvc.perform(get(base + "/ingresso").with(csrf())).andExpect(redirectedUrl("/reservas/minhas"));
        mvc.perform(post(url + "/simular").with(csrf())).andExpect(redirectedUrl(base + "/ingresso"));

        String codigo = ler(reservaRepository.findById(Long.valueOf(base.replace("/reservas/", ""))).orElseThrow()).getCodigoIngresso();
        String html = mvc.perform(get(base + "/ingresso").with(csrf())).andExpect(status().isOk())
                .andExpect(content().string(containsString(codigo))).andReturn().getResponse().getContentAsString();
        assertThat(lerQrCode(html)).isEqualTo("http://localhost:8080/ingressos/" + codigo);
        mvc.perform(get("/reservas/minhas").with(csrf())).andExpect(content().string(containsString("Ver ingresso")));
        mvc.perform(get("/ingressos/" + codigo)).andExpect(status().isForbidden());
        mvc.perform(post("/ingressos/" + codigo + "/entrada").with(csrf())).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = CLIENTE)
    void naoAcessaReservaDeOutraPessoa() throws Exception {
        Reserva alheia = reservaService.criarReserva(sessaoId, "I1", ADMIN);
        String base = "/reservas/" + alheia.getId();
        mvc.perform(get(base + "/pagamento")).andExpect(redirectedUrl("/reservas/minhas"));
        mvc.perform(get(base + "/ingresso")).andExpect(redirectedUrl("/reservas/minhas"));
        mvc.perform(post(base + "/pagamento/simular").with(csrf())).andExpect(redirectedUrl("/reservas/minhas"));
        assertThat(ler(alheia).getStatus()).isEqualTo("PENDENTE");
    }

    @Test
    @WithMockUser(username = ADMIN, roles = "ADMIN")
    void adminConfereERegistraAEntrada() throws Exception {
        String codigo = paga("J1").getCodigoIngresso();
        mvc.perform(get("/ingressos").with(csrf()).param("codigo", codigo))
                .andExpect(content().string(containsString("Registrar entrada")))
                .andExpect(content().string(containsString("esta sessão não é hoje")));
        mvc.perform(post("/ingressos/" + codigo + "/entrada").with(csrf())).andExpect(flash().attributeExists("success"));
        mvc.perform(post("/ingressos/" + codigo + "/entrada").with(csrf())).andExpect(flash().attributeExists("error"));
        mvc.perform(get("/ingressos/" + codigo).with(csrf())).andExpect(content().string(containsString("Já usado em")));
        mvc.perform(get("/ingressos/NADA").with(csrf())).andExpect(content().string(containsString("Nenhum ingresso")));
        mvc.perform(get("/ingressos").with(csrf())).andExpect(status().isOk());
    }

    // Decodifica o SVG com um leitor de QR Code de verdade
    private String lerQrCode(String html) throws Exception {
        Matcher tamanho = Pattern.compile("viewBox=\"0 0 (\\d+) \\d+\"").matcher(html);
        assertThat(tamanho.find()).isTrue();
        int n = Integer.parseInt(tamanho.group(1)), escala = 4, lado = n * escala;
        int[] pixels = new int[lado * lado];
        Arrays.fill(pixels, 0xFFFFFF);
        Matcher ponto = Pattern.compile("M(\\d+) (\\d+)h1v1h-1z").matcher(html);
        while (ponto.find()) {
            int x = Integer.parseInt(ponto.group(1)), y = Integer.parseInt(ponto.group(2));
            for (int i = 0; i < escala * escala; i++) {
                pixels[(y * escala + i / escala) * lado + x * escala + i % escala] = 0;
            }
        }
        return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(
                new RGBLuminanceSource(lado, lado, pixels)))).getText();
    }
}
