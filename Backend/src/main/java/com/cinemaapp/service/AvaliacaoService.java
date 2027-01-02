package com.cinemaapp.service;

import com.cinemaapp.models.Avaliacao;
import com.cinemaapp.models.Reserva;
import com.cinemaapp.repository.AvaliacaoRepository;
import com.cinemaapp.repository.ReservaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Notas dos filmes. Só avalia quem usou o ingresso, e depois que a sessão termina. */
@Service
public class AvaliacaoService {

    public record Media(String nota, long total) {
        public String getTexto() { return nota + " de 5, " + total + (total == 1 ? " nota" : " notas"); }
    }

    private final AvaliacaoRepository avaliacaoRepository;
    private final ReservaRepository reservaRepository;

    public AvaliacaoService(AvaliacaoRepository avaliacaoRepository, ReservaRepository reservaRepository) {
        this.avaliacaoRepository = avaliacaoRepository;
        this.reservaRepository = reservaRepository;
    }

    /** Média de cada filme que já tem nota. */
    public Map<Long, Media> medias() {
        return avaliacaoRepository.calcularMedias().stream().collect(Collectors.toMap(l -> (Long) l[0],
                l -> new Media(String.format(Locale.of("pt", "BR"), "%.1f", ((Number) l[1]).doubleValue()), (Long) l[2])));
    }

    /** Notas dadas por uma pessoa, por filme. */
    public Map<Long, Integer> daPessoa(Long usuarioId) {
        return avaliacaoRepository.findByUsuarioId(usuarioId).stream()
                .collect(Collectors.toMap(Avaliacao::getFilmeId, Avaliacao::getNota));
    }

    /** Dá ou troca a nota do filme da reserva; zero tira a nota. */
    @Transactional
    public void avaliar(Long reservaId, String email, int nota) {
        if (nota < 0 || nota > 5) throw new IllegalArgumentException("A nota vai de 1 a 5.");
        // o administrador vê as reservas dos outros, mas não dá nota por eles
        Reserva reserva = reservaRepository.findCompletaById(reservaId)
                .filter(r -> r.getUsuario().getEmail().equals(email))
                .orElseThrow(() -> new IllegalArgumentException("Reserva não encontrada."));
        if (!reserva.isAssistida()) {
            throw new IllegalArgumentException("A nota pode ser dada depois da sessão, por quem usou o ingresso.");
        }
        Long filmeId = reserva.getSessao().getFilme().getId(), usuarioId = reserva.getUsuario().getId();
        Avaliacao atual = avaliacaoRepository.findByFilmeIdAndUsuarioId(filmeId, usuarioId).orElse(null);
        if (nota == 0) {
            if (atual != null) avaliacaoRepository.delete(atual);
            return;
        }
        if (atual == null) atual = new Avaliacao(filmeId, usuarioId);
        atual.setNota(nota);
        avaliacaoRepository.save(atual);
    }
}
