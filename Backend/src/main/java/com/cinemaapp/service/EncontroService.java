package com.cinemaapp.service;

import com.cinemaapp.models.Sessao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Amigos escolhendo poltronas juntos, cada um no seu aparelho.
 * <p>
 * Tudo vive na memória e some sozinho: o apelido que a pessoa digitou nunca chega ao banco. Combinar um lugar aqui
 * não o reserva. Quem garante a poltrona continua sendo só {@link ReservaService}, com a trava da sessão.
 */
@Service
public class EncontroService {

    public static final int MAXIMO_DE_PESSOAS = 8;
    static final int MAXIMO_DE_POLTRONAS = 10, MAXIMO_DE_ENCONTROS = 2_000, ENTRADAS_POR_ORIGEM = 120;
    private static final long SEGUNDO = 1_000, MINUTO = 60 * SEGUNDO;
    /** Sem notícia por esse tempo, a pessoa sai da sala dos outros e solta os lugares. */
    private static final long AUSENTE = 30 * SEGUNDO;
    /** Quem foi pagar sai da página, mas os amigos continuam vendo onde ela vai sentar. */
    private static final long COMPRANDO = 15 * MINUTO;
    private static final long ABANDONADO = 30 * MINUTO, JANELA_DE_ENTRADAS = 10 * MINUTO, CHAMADA = 60 * SEGUNDO, FOTO_DO_MAPA = 2 * SEGUNDO;

    /** Mensagem que pode aparecer para a pessoa. */
    public static class EncontroException extends RuntimeException {
        public final int status;
        EncontroException(int status, String mensagem) { super(mensagem); this.status = status; }
    }

    public record Entrada(String codigo, String chave, long sessaoId) {}
    public record Pessoa(String nome, int cor, List<String> poltronas, boolean eu, boolean comprando) {}
    /** @param sessaoHa há quantos milissegundos alguém do grupo começou a viver a sessão, ou null */
    public record Estado(List<Pessoa> pessoas, Set<String> ocupadas, Long sessaoHa, String quemComecou) {}

    private static final class Membro {
        final String nome; final int cor;
        Set<String> poltronas = new LinkedHashSet<>();
        boolean comprando; long visto;
        Membro(String nome, int cor, long visto) { this.nome = nome; this.cor = cor; this.visto = visto; }
        boolean presente(long agora) { return agora - visto < (comprando ? COMPRANDO : AUSENTE); }
    }

    private static final class Encontro {
        final long sessaoId; final Set<String> mapa;
        final Map<String, Membro> membros = new LinkedHashMap<>();
        long usado, comecou = -1; String quemComecou; boolean encerrado;
        Encontro(long sessaoId, Set<String> mapa) { this.sessaoId = sessaoId; this.mapa = mapa; }
    }

    private record Foto(long quando, Set<String> ocupadas) {}
    private record Entradas(long desde, int total) {}

    private final Map<String, Encontro> encontros = new ConcurrentHashMap<>();
    private final Map<Long, Foto> fotos = new ConcurrentHashMap<>();
    private final Map<String, Entradas> entradas = new ConcurrentHashMap<>();
    private final SessaoService sessaoService;
    private final LongSupplier relogio;

    @Autowired
    public EncontroService(SessaoService sessaoService) { this(sessaoService, () -> System.nanoTime() / 1_000_000); }

    public EncontroService(SessaoService sessaoService, LongSupplier relogio) {
        this.sessaoService = sessaoService;
        this.relogio = relogio;
    }

    public Entrada criar(long sessaoId, String nome, String origem) {
        String apelido = apelido(nome);
        long agora = relogio.getAsLong();
        contarEntrada(origem, agora);
        Sessao sessao = sessaoService.findById(sessaoId).filter(Sessao::isAbertaParaReserva)
                .orElseThrow(() -> new EncontroException(404, "Esta sessão não está mais disponível."));
        if (encontros.size() >= MAXIMO_DE_ENCONTROS) {
            limpar(agora);
            if (encontros.size() >= MAXIMO_DE_ENCONTROS) throw new EncontroException(503, "Há grupos demais agora. Tente de novo em alguns minutos.");
        }
        Encontro e = new Encontro(sessaoId, MapaAssentos.daSala(sessao.getCapacidade()));
        String codigo = CodigoIngresso.novo();
        Entrada entrada = incluir(codigo, e, apelido, agora);
        encontros.put(codigo, e);
        return entrada;
    }

    public Entrada entrar(String codigo, String nome, String origem) {
        String apelido = apelido(nome);
        long agora = relogio.getAsLong();
        contarEntrada(origem, agora);
        String limpo = CodigoIngresso.normalizar(codigo);
        Encontro e = achar(limpo);
        synchronized (e) {
            conferir(e);
            // quem só trocou de aplicativo por um minuto continua no grupo, a menos que falte espaço
            if (e.membros.size() >= MAXIMO_DE_PESSOAS) e.membros.values().removeIf(m -> !m.presente(agora));
            if (e.membros.size() >= MAXIMO_DE_PESSOAS) throw new EncontroException(409, "Este grupo já tem " + MAXIMO_DE_PESSOAS + " pessoas.");
            return incluir(limpo, e, apelido, agora);
        }
    }

    /**
     * Conta ao grupo o que a pessoa escolheu e devolve o que os outros escolheram.
     * Se dois amigos tocam na mesma poltrona, ela fica com quem chegou primeiro.
     */
    public Estado atualizar(String codigo, String chave, Collection<String> poltronas, boolean comprando, boolean comecar) {
        long agora = relogio.getAsLong();
        Encontro e = achar(CodigoIngresso.normalizar(codigo));
        Set<String> ocupadas = ocupadas(e.sessaoId, agora); // vai ao banco: fora da trava do grupo
        synchronized (e) {
            conferir(e);
            Membro eu = chave == null ? null : e.membros.get(chave);
            if (eu == null) throw new EncontroException(404, "Você não está mais neste grupo.");
            eu.visto = agora; e.usado = agora;
            // ausente solta os lugares, mas pode voltar com a mesma chave enquanto o grupo existir
            Set<String> minhas = new LinkedHashSet<>();
            for (String p : poltronas == null ? List.<String>of() : poltronas) {
                if (p == null) continue;
                if (minhas.size() == MAXIMO_DE_POLTRONAS) break;
                boolean deOutro = e.membros.values().stream().anyMatch(m -> m != eu && m.presente(agora) && m.poltronas.contains(p));
                if (e.mapa.contains(p) && !deOutro) minhas.add(p);
            }
            eu.poltronas = minhas;
            eu.comprando = comprando && !minhas.isEmpty();
            if (comecar && (e.comecou < 0 || agora - e.comecou > CHAMADA)) { e.comecou = agora; e.quemComecou = eu.nome; }
            boolean chamando = e.comecou >= 0 && agora - e.comecou <= CHAMADA;
            List<Pessoa> pessoas = new ArrayList<>();
            for (Membro m : e.membros.values()) {
                if (m.presente(agora)) pessoas.add(new Pessoa(m.nome, m.cor, List.copyOf(m.poltronas), m == eu, m.comprando));
            }
            return new Estado(pessoas, ocupadas, chamando ? agora - e.comecou : null, chamando ? e.quemComecou : null);
        }
    }

    public void sair(String codigo, String chave) {
        String limpo = CodigoIngresso.normalizar(codigo);
        Encontro e = encontros.get(limpo);
        if (e == null || chave == null) return;
        synchronized (e) {
            e.membros.remove(chave);
            if (e.membros.isEmpty()) { e.encerrado = true; encontros.remove(limpo, e); }
        }
    }

    public int abertos() { return encontros.size(); }

    private Entrada incluir(String codigo, Encontro e, String apelido, long agora) {
        int cor = 0;
        while (corEmUso(e, cor)) cor++;
        String chave = CodigoIngresso.novo() + CodigoIngresso.novo();
        e.membros.put(chave, new Membro(apelido, cor, agora));
        e.usado = agora;
        return new Entrada(codigo, chave, e.sessaoId);
    }

    private static boolean corEmUso(Encontro e, int cor) { return e.membros.values().stream().anyMatch(m -> m.cor == cor); }

    private Encontro achar(String codigo) {
        Encontro e = encontros.get(codigo);
        if (e == null) throw new EncontroException(404, "Este convite não vale mais. Peça um novo ou crie o seu grupo.");
        return e;
    }

    private static void conferir(Encontro e) {
        if (e.encerrado) throw new EncontroException(404, "Este convite não vale mais. Peça um novo ou crie o seu grupo.");
    }

    private Set<String> ocupadas(long sessaoId, long agora) {
        Foto f = fotos.get(sessaoId);
        if (f == null || agora - f.quando() > FOTO_DO_MAPA) {
            f = new Foto(agora, Set.copyOf(sessaoService.getAssentosOcupados(sessaoId)));
            fotos.put(sessaoId, f);
            if (fotos.size() > 500) fotos.values().removeIf(x -> agora - x.quando() > FOTO_DO_MAPA);
        }
        return f.ocupadas();
    }

    private void limpar(long agora) {
        encontros.forEach((codigo, e) -> {
            synchronized (e) {
                if (agora - e.usado > ABANDONADO) { e.encerrado = true; encontros.remove(codigo, e); }
            }
        });
    }

    // impede que um só aparelho encha a memória de grupos ou tente adivinhar convites
    private void contarEntrada(String origem, long agora) {
        if (entradas.size() > 10_000) entradas.values().removeIf(x -> agora - x.desde() > JANELA_DE_ENTRADAS);
        Entradas atual = entradas.merge(String.valueOf(origem), new Entradas(agora, 1),
                (antes, novo) -> agora - antes.desde() > JANELA_DE_ENTRADAS ? novo : new Entradas(antes.desde(), antes.total() + 1));
        if (atual.total() > ENTRADAS_POR_ORIGEM) throw new EncontroException(429, "Muitas tentativas seguidas. Espere alguns minutos.");
    }

    private static String apelido(String nome) {
        String limpo = nome == null ? "" : nome.replaceAll("[\\p{C}\\p{Z}]+", " ").strip();
        if (limpo.isEmpty()) throw new EncontroException(400, "Escreva como você quer aparecer para os amigos.");
        if (limpo.codePointCount(0, limpo.length()) > 20) limpo = limpo.substring(0, limpo.offsetByCodePoints(0, 20)).strip();
        return limpo;
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 5 * MINUTO)
    void limparAbandonados() { limpar(relogio.getAsLong()); }
}
