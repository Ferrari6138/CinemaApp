package com.cinemaapp.repository;

import com.cinemaapp.models.SalaAcessivel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SalaAcessivelRepository extends JpaRepository<SalaAcessivel, Long> {

    Optional<SalaAcessivel> findByCinemaIdAndSala(Long cinemaId, String sala);
}
