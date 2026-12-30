package com.cinemaapp.repository;

import com.cinemaapp.models.Lancamento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface LancamentoRepository extends JpaRepository<Lancamento, Long> {

    // Quem já entrou em cartaz sai da lista mesmo antes da próxima atualização
    @Query("SELECT l FROM Lancamento l WHERE l.estreia > :hoje AND NOT EXISTS "
            + "(SELECT f.id FROM Filme f WHERE f.tmdbId = l.tmdbId AND (f.emCartaz IS NULL OR f.emCartaz = true)) "
            + "ORDER BY l.estreia, l.titulo")
    List<Lancamento> findProximos(@Param("hoje") LocalDate hoje);
}
