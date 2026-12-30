package com.cinemaapp.service;

import com.cinemaapp.models.Filme;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.SessaoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class FilmeService {

    private final FilmeRepository filmeRepository;
    private final SessaoRepository sessaoRepository;
    private final ReservaRepository reservaRepository;

    public FilmeService(FilmeRepository filmeRepository, SessaoRepository sessaoRepository,
                        ReservaRepository reservaRepository) {
        this.filmeRepository = filmeRepository;
        this.sessaoRepository = sessaoRepository;
        this.reservaRepository = reservaRepository;
    }

    public List<Filme> findAll() {
        return filmeRepository.findAll();
    }

    public Optional<Filme> findById(Long id) {
        return filmeRepository.findByIdWithSessoes(id);
    }

    public List<Filme> search(String query) {
        if (query == null || query.isBlank()) return findAll();
        return filmeRepository.search(query);
    }

    public List<Filme> findByGenero(Long generoId) {
        return filmeRepository.findByGeneroId(generoId);
    }

    public Filme save(Filme filme) {
        return filmeRepository.save(filme);
    }

    /**
     * Exclui o filme e suas sessões, a menos que haja reservas ativas: elas seriam
     * apagadas junto.
     */
    @Transactional
    public void deleteById(Long id) {
        sessaoRepository.findByFilmeIdParaExclusao(id);
        long ativas = reservaRepository.countAtivasByFilmeId(id, LocalDateTime.now());
        if (ativas > 0) {
            throw new ExclusaoBloqueadaException("Este filme tem " + ativas
                    + " reserva(s) ativa(s). Para escondê-lo dos clientes, edite o filme e desmarque \"Em cartaz\".");
        }
        filmeRepository.deleteById(id);
    }

    public long count() {
        return filmeRepository.count();
    }
}
