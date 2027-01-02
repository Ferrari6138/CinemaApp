package com.cinemaapp.service;

import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.SessaoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

@Service
public class SessaoService {

    private final SessaoRepository sessaoRepository;
    private final ReservaRepository reservaRepository;

    public SessaoService(SessaoRepository sessaoRepository, ReservaRepository reservaRepository) {
        this.sessaoRepository = sessaoRepository;
        this.reservaRepository = reservaRepository;
    }

    public List<Sessao> findAll() {
        return sessaoRepository.findAll();
    }

    public Optional<Sessao> findById(Long id) {
        return sessaoRepository.findByIdWithFilme(id);
    }

    public List<Sessao> findFuturasByFilme(Long filmeId) {
        return sessaoRepository.findFuturasByFilmeId(filmeId, LocalDateTime.now());
    }

    /** Sessões abertas de todos os filmes, em ordem de horário. */
    public List<Sessao> findFuturas() {
        return sessaoRepository.findFuturas(LocalDateTime.now());
    }

    /** Quantas pessoas têm ingresso para as sessões que começam nas próximas horas. */
    public long pessoasChegando(int horas) {
        LocalDateTime agora = LocalDateTime.now();
        return reservaRepository.contarPessoasEntre(agora, agora.plusHours(horas));
    }

    public Map<Long, List<Sessao>> futurasPorFilme() {
        return findFuturas().stream().collect(Collectors.groupingBy(s -> s.getFilme().getId()));
    }

    /** Assentos ocupados, sem contar a tentativa não paga da própria pessoa, que será substituída. */
    public Set<String> getAssentosOcupadosPara(Long sessaoId, String email) {
        Set<String> ocupados = getAssentosOcupados(sessaoId);
        if (email != null) {
            reservaRepository.findPendentes(sessaoId, email)
                    .forEach(r -> Arrays.asList(r.getAssentos().split(",")).forEach(ocupados::remove));
        }
        return ocupados;
    }

    public Sessao save(Sessao sessao) {
        return sessaoRepository.save(sessao);
    }

    /**
     * Grava a edição de uma sessão, sem deixar que a sala encolha por cima de um lugar já reservado.
     *
     * @return quantas reservas ativas a sessão tem
     */
    @Transactional
    public long atualizar(Sessao editada) {
        Sessao atual = sessaoRepository.findByIdParaReserva(editada.getId()).orElseThrow();
        Set<String> perdidos = new TreeSet<>(getAssentosOcupados(atual.getId()));
        perdidos.removeAll(MapaAssentos.daSala(editada.getCapacidade()));
        if (!perdidos.isEmpty()) {
            throw new IllegalArgumentException("Com " + editada.getCapacidade()
                    + " poltronas, estes lugares já reservados deixariam de existir: " + String.join(", ", perdidos) + ".");
        }
        atual.setCinema(editada.getCinema());
        atual.setDataHora(editada.getDataHora());
        atual.setSala(editada.getSala());
        atual.setCapacidade(editada.getCapacidade());
        atual.setAudio(editada.getAudio());
        return reservaRepository.countAtivasBySessaoId(atual.getId(), LocalDateTime.now());
    }

    /**
     * Pausa ou reabre as vendas. Quem já comprou não é afetado: o ingresso continua valendo.
     *
     * @return quantas reservas ativas a sessão tem
     */
    @Transactional
    public long mudarVendas(Long id, boolean abertas) {
        Sessao sessao = sessaoRepository.findByIdParaReserva(id).orElseThrow();
        if (abertas && !Boolean.TRUE.equals(sessao.getAtiva())) {
            if (!sessao.getDataHora().isAfter(LocalDateTime.now())) {
                throw new IllegalArgumentException("Esta sessão já começou.");
            }
            if (sessao.getCinema() != null) {
                buscarConflito(sessao).ifPresent(outra -> {
                    throw new IllegalArgumentException("A sala (" + sessao.getSala() + ") agora está com \"" + outra.getFilme().getTitulo()
                            + "\" nesse horário. Mude a sala ou o horário antes de reabrir as vendas.");
                });
            }
        }
        sessao.setAtiva(abertas);
        sessao.setPausada(!abertas);
        return reservaRepository.countAtivasBySessaoId(id, LocalDateTime.now());
    }

    /**
     * Exclui a sessão, a menos que haja reservas ativas: elas seriam apagadas junto.
     */
    @Transactional
    public void deleteById(Long id) {
        Sessao sessao = sessaoRepository.findByIdParaReserva(id).orElseThrow();
        long ativas = reservaRepository.countAtivasBySessaoId(id, LocalDateTime.now());
        if (ativas > 0) {
            throw new ExclusaoBloqueadaException("Esta sessão tem " + ativas + (sessao.getDataHora().isAfter(LocalDateTime.now())
                    ? " reserva(s) ativa(s). Cancele as reservas antes de excluir."
                    : " reserva(s) paga(s) e já começou. Ela fica no histórico, porque os relatórios contam com essas vendas."));
        }
        sessaoRepository.deleteById(id);
    }

    /**
     * Procura outra sessão, à venda ou com ingressos já vendidos, que ocupe a mesma sala do mesmo cinema em algum momento
     * da exibição. Uma sessão pode começar no minuto em que a anterior termina.
     */
    @Transactional(readOnly = true)
    public Optional<Sessao> buscarConflito(Sessao nova) {
        LocalDateTime inicio = nova.getDataHora();
        LocalDateTime fim = nova.getTermino();
        return sessaoRepository.findOcupandoSala(nova.getCinema().getId(), nova.getSala(), inicio.minusDays(1), fim, LocalDateTime.now())
                .stream()
                .filter(s -> !s.getId().equals(nova.getId()))
                .filter(s -> s.getTermino().isAfter(inicio))
                .findFirst();
    }

    public Set<String> getAssentosOcupados(Long sessaoId) {
        Set<String> ocupados = new HashSet<>();
        List<Reserva> reservas = reservaRepository.findAtivasBySessaoId(sessaoId, LocalDateTime.now());
        for (Reserva r : reservas) {
            if (r.getAssentos() != null && !r.getAssentos().isBlank()) {
                ocupados.addAll(Arrays.asList(r.getAssentos().split(",")));
            }
        }
        return ocupados;
    }

    public int getAssentosDisponiveis(Long sessaoId) {
        Sessao sessao = sessaoRepository.findById(sessaoId).orElseThrow();
        Integer ocupados = reservaRepository.countAssentosOcupados(sessaoId, LocalDateTime.now());
        return sessao.getCapacidade() - (ocupados != null ? ocupados : 0);
    }
}
