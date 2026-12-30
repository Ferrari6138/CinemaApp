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
     * Exclui a sessão, a menos que haja reservas ativas: elas seriam apagadas junto.
     */
    @Transactional
    public void deleteById(Long id) {
        sessaoRepository.findByIdParaReserva(id);
        long ativas = reservaRepository.countAtivasBySessaoId(id, LocalDateTime.now());
        if (ativas > 0) {
            throw new ExclusaoBloqueadaException("Esta sessão tem " + ativas
                    + " reserva(s) ativa(s). Cancele as reservas antes de excluir.");
        }
        sessaoRepository.deleteById(id);
    }

    /**
     * Procura outra sessão ativa que ocupe a mesma sala do mesmo cinema em algum momento
     * da exibição. Uma sessão pode começar no minuto em que a anterior termina.
     */
    @Transactional(readOnly = true)
    public Optional<Sessao> buscarConflito(Sessao nova) {
        LocalDateTime inicio = nova.getDataHora();
        LocalDateTime fim = nova.getTermino();
        return sessaoRepository.findAtivasNaSala(nova.getCinema().getId(), nova.getSala(), inicio.minusDays(1), fim)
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
