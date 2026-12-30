package com.cinemaapp.repository;

import com.cinemaapp.models.Sessao;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SessaoRepository extends JpaRepository<Sessao, Long> {

    @Query("SELECT s FROM Sessao s JOIN FETCH s.filme LEFT JOIN FETCH s.cinema WHERE s.id = :id")
    Optional<Sessao> findByIdWithFilme(@Param("id") Long id);

    // Trava a linha da sessão até o fim da transação, para que duas reservas da mesma
    // sessão sejam processadas uma de cada vez
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sessao s WHERE s.id = :id")
    Optional<Sessao> findByIdParaReserva(@Param("id") Long id);

    // Mesma trava, para que nenhuma reserva entre enquanto o filme é excluído
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sessao s WHERE s.filme.id = :filmeId ORDER BY s.id")
    List<Sessao> findByFilmeIdParaExclusao(@Param("filmeId") Long filmeId);

    List<Sessao> findByFilmeIdAndAtivaTrue(Long filmeId);

    @Query("SELECT s FROM Sessao s WHERE s.filme.id = :filmeId AND s.ativa = true AND s.dataHora > :agora ORDER BY s.dataHora ASC")
    List<Sessao> findFuturasByFilmeId(@Param("filmeId") Long filmeId, @Param("agora") LocalDateTime agora);

    @Query("SELECT s FROM Sessao s WHERE s.ativa = true ORDER BY s.dataHora ASC")
    List<Sessao> findAllAtivas();

    @Query("SELECT s FROM Sessao s JOIN FETCH s.filme LEFT JOIN FETCH s.cinema WHERE s.ativa = true "
            + "AND s.dataHora > :agora ORDER BY s.dataHora, s.id")
    List<Sessao> findFuturas(@Param("agora") LocalDateTime agora);

    // candidatas a conflito de sala; SessaoService compara os horários
    @Query("SELECT s FROM Sessao s JOIN FETCH s.filme WHERE s.ativa = true AND s.cinema.id = :cinemaId "
            + "AND s.sala = :sala AND s.dataHora > :de AND s.dataHora < :ate ORDER BY s.dataHora")
    List<Sessao> findAtivasNaSala(@Param("cinemaId") Long cinemaId, @Param("sala") String sala,
                                  @Param("de") LocalDateTime de, @Param("ate") LocalDateTime ate);

    @Query("SELECT DISTINCT s.sala FROM Sessao s WHERE s.cinema.id = :cinemaId")
    List<String> findSalas(@Param("cinemaId") Long cinemaId);

    // backfill: sessões antigas criadas antes do campo cinema existir
    List<Sessao> findByCinemaIsNull();
}
