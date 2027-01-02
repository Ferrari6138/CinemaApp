package com.cinemaapp.service;

import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.SessaoRepository;
import com.cinemaapp.repository.UsuarioRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class ReservaService {

    private static final String PENDENTE = "PENDENTE";
    private static final String CANCELADA = "CANCELADA";

    @Value("${app.reserva.minutos-para-pagar:10}")
    private int minutosParaPagar;

    @PersistenceContext
    private EntityManager entityManager;

    private final ReservaRepository reservaRepository;
    private final UsuarioRepository usuarioRepository;
    private final SessaoRepository sessaoRepository;
    private final SessaoService sessaoService;
    private final LugaresAcessiveis lugaresAcessiveis;

    public ReservaService(ReservaRepository reservaRepository,
                          UsuarioRepository usuarioRepository,
                          SessaoRepository sessaoRepository,
                          SessaoService sessaoService,
                          LugaresAcessiveis lugaresAcessiveis) {
        this.lugaresAcessiveis = lugaresAcessiveis;
        this.reservaRepository = reservaRepository;
        this.usuarioRepository = usuarioRepository;
        this.sessaoRepository = sessaoRepository;
        this.sessaoService = sessaoService;
    }

    @Transactional
    public Reserva criarReserva(Long sessaoId, String assentosSelecionados, String emailUsuario) {
        return criarReserva(sessaoId, assentosSelecionados, emailUsuario, false);
    }

    /**
     * @param declaraPrecisar a pessoa confirmou que alguém do grupo precisa dos lugares de cadeirante
     *                        ou acompanhante. Só autoriza a reserva: não é guardado em lugar nenhum.
     */
    @Transactional
    public Reserva criarReserva(Long sessaoId, String assentosSelecionados, String emailUsuario, boolean declaraPrecisar) {
        Usuario usuario = usuarioRepository.findByEmail(emailUsuario)
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));

        Sessao sessao = sessaoRepository.findByIdParaReserva(sessaoId)
                .orElseThrow(() -> new RuntimeException("Sessão não encontrada"));

        if (!sessao.isAbertaParaReserva()) {
            throw new RuntimeException("Esta sessão não está mais disponível para reservas.");
        }

        BigDecimal preco = sessao.getFilme().getPreco();
        if (preco == null) {
            throw new RuntimeException("Este filme está sem preço cadastrado. Tente novamente mais tarde.");
        }

        // Quem volta ao mapa para trocar de lugar não deve encontrar os próprios assentos
        // ocupados pela tentativa anterior que não foi paga
        reservaRepository.findBySessaoIdAndUsuarioIdAndStatus(sessaoId, usuario.getId(), PENDENTE)
                .forEach(anterior -> anterior.setStatus(CANCELADA));

        Set<String> existentes = MapaAssentos.daSala(sessao.getCapacidade());
        Set<String> ocupados = sessaoService.getAssentosOcupados(sessaoId);
        Set<String> assentos = new LinkedHashSet<>();
        for (String item : assentosSelecionados.split(",", -1)) {
            String assento = item.trim();
            if (!existentes.contains(assento)) {
                throw new RuntimeException("Seleção de assentos inválida. Escolha os lugares no mapa.");
            }
            if (!assentos.add(assento)) {
                throw new RuntimeException("O assento " + assento + " foi selecionado mais de uma vez.");
            }
            if (ocupados.contains(assento)) {
                throw new RuntimeException("Assento " + assento + " já está ocupado.");
            }
        }

        if (!declaraPrecisar) {
            Map<String, String> acessiveis = lugaresAcessiveis.daSessao(sessao);
            for (String assento : assentos) {
                if (acessiveis.containsKey(assento)) {
                    throw new RuntimeException("O lugar " + assento + " é para " + acessiveis.get(assento)
                            + ". Para reservá-lo, confirme que alguém do grupo precisa dele.");
                }
            }
        }

        int quantidade = assentos.size();
        BigDecimal valorTotal = preco.multiply(BigDecimal.valueOf(quantidade));

        Reserva reserva = new Reserva();
        reserva.setUsuario(usuario);
        reserva.setSessao(sessao);
        reserva.setQuantidade(quantidade);
        reserva.setAssentos(String.join(",", assentos));
        reserva.setDataReserva(LocalDateTime.now());
        reserva.setStatus(PENDENTE);
        reserva.setExpiraEm(LocalDateTime.now().plusMinutes(minutosParaPagar));
        reserva.setValorTotal(valorTotal);

        return reservaRepository.save(reserva);
    }

    public Optional<Reserva> findById(Long id) {
        return reservaRepository.findCompletaById(id);
    }

    public List<Reserva> findByUsuarioId(Long usuarioId) {
        return reservaRepository.findByUsuarioId(usuarioId);
    }

    public List<Reserva> findReservasAtivasByEmail(String email) {
        Usuario usuario = usuarioRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("Usuário não encontrado"));
        return reservaRepository.findAtivasByUsuarioId(usuario.getId(), LocalDateTime.now());
    }

    /** Reservas mais recentes primeiro, 25 por página. */
    public Page<Reserva> buscar(String busca, String situacao, int pagina) {
        return reservaRepository.buscar(busca.strip().toLowerCase(), situacao, LocalDateTime.now(),
                PageRequest.of(Math.max(0, pagina - 1), 25));
    }

    public List<Reserva> findRecentes() {
        return reservaRepository.findTop10ByOrderByDataReservaDesc();
    }

    @Transactional
    public void cancelarReserva(Long id) {
        Reserva reserva = travar(id);
        if (!reserva.isCancelavel()) {
            throw new RuntimeException(reserva.getEntradaEm() != null
                    ? "Este ingresso já foi usado e não pode ser cancelado."
                    : reserva.isConfirmada() ? "A sessão já começou e o ingresso não pode mais ser cancelado."
                    : "Esta reserva não está mais ativa.");
        }
        reserva.setStatus(CANCELADA);
    }

    /** Confirma a reserva depois do pagamento e emite o ingresso. Repetir a chamada não tem efeito. */
    @Transactional
    public void confirmarPagamento(Long id) {
        Reserva reserva = travar(id);
        if (reserva.isConfirmada()) return;
        if (!reserva.isAguardandoPagamento()) {
            throw new RuntimeException("O prazo para pagar terminou e os assentos foram liberados. Faça uma nova reserva.");
        }
        reserva.setStatus("CONFIRMADA");
        reserva.setPagoEm(LocalDateTime.now());
        reserva.setCodigoIngresso(CodigoIngresso.novo());
    }

    /** Reserva com o código do ingresso; emite o código das reservas anteriores a esse recurso. */
    @Transactional
    public Reserva comIngresso(Long id) {
        Reserva reserva = travar(id);
        if (!reserva.isConfirmada()) {
            throw new RuntimeException("O ingresso só fica disponível depois do pagamento.");
        }
        if (reserva.getCodigoIngresso() == null) reserva.setCodigoIngresso(CodigoIngresso.novo());
        return reserva;
    }

    public Optional<Reserva> findByIngresso(String codigo) {
        return reservaRepository.findByCodigoIngresso(CodigoIngresso.normalizar(codigo));
    }

    /** Marca o ingresso como usado. Só a primeira tentativa tem sucesso. */
    @Transactional
    public void registrarEntrada(String codigo) {
        Long id = findByIngresso(codigo).map(Reserva::getId)
                .orElseThrow(() -> new RuntimeException("Ingresso não encontrado."));
        Reserva reserva = travar(id);
        if (!reserva.isConfirmada()) throw new RuntimeException("Este ingresso foi cancelado.");
        if (reserva.getEntradaEm() != null) throw new RuntimeException("Este ingresso já foi usado.");
        reserva.setEntradaEm(LocalDateTime.now());
    }

    @Transactional
    @Scheduled(fixedDelayString = "${app.reserva.limpeza-ms:60000}")
    public void marcarExpiradas() {
        reservaRepository.marcarExpiradas(LocalDateTime.now());
    }

    // Trava a sessão antes de ler a reserva: pagar, cancelar e reservar a mesma sessão
    // acontecem um de cada vez, e um pagamento no último segundo não disputa o assento
    private Reserva travar(Long id) {
        Long sessaoId = reservaRepository.findSessaoId(id)
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));
        sessaoRepository.findByIdParaReserva(sessaoId);
        Reserva reserva = reservaRepository.findCompletaById(id)
                .orElseThrow(() -> new RuntimeException("Reserva não encontrada"));
        // Se a tela já tinha carregado a reserva, a consulta devolve aquela cópia, anterior à trava
        entityManager.refresh(reserva);
        return reserva;
    }

    public Long countConfirmadas() {
        return reservaRepository.countConfirmadas();
    }

    public BigDecimal sumReceita() {
        return reservaRepository.sumReceita();
    }
}
