package com.cinemaapp.repository;

import com.cinemaapp.models.Genero;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public interface GeneroRepository extends JpaRepository<Genero, Long> {
    Optional<Genero> findByNome(String nome);
    Optional<Genero> findByNomeIgnoreCase(String nome);
    boolean existsByNome(String nome);

    /** Ordem alfabética do português: "Ação" antes de "Animação", seja qual for a configuração do banco. */
    default List<Genero> emOrdem() {
        return findAll().stream().sorted(Comparator.comparing(Genero::getNome, Collator.getInstance(Locale.of("pt", "BR")))).toList();
    }

    // pares [id do gênero, total de filmes]
    @Query("SELECT g.id, COUNT(f) FROM Filme f JOIN f.generos g GROUP BY g.id")
    List<Object[]> contarFilmes();
}
