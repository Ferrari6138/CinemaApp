package com.cinemaapp.repository;

import com.cinemaapp.models.Avaliacao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AvaliacaoRepository extends JpaRepository<Avaliacao, Long> {

    Optional<Avaliacao> findByFilmeIdAndUsuarioId(Long filmeId, Long usuarioId);

    List<Avaliacao> findByUsuarioId(Long usuarioId);

    void deleteByUsuarioId(Long usuarioId);

    // trios [id do filme, média, total]
    @Query("SELECT a.filmeId, AVG(a.nota), COUNT(a) FROM Avaliacao a GROUP BY a.filmeId")
    List<Object[]> calcularMedias();
}
