package com.cinemaapp.repository;

import com.cinemaapp.models.Sessao;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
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

    @Query("SELECT s FROM Sessao s JOIN FETCH s.filme LEFT JOIN FETCH s.cinema WHERE s.pausada = true AND s.dataHora > :agora")
    List<Sessao> findPausadas(@Param("agora") LocalDateTime agora);

    @Query("SELECT s FROM Sessao s WHERE s.ativa = true ORDER BY s.dataHora ASC")
    List<Sessao> findAllAtivas();

    @Query("SELECT s FROM Sessao s JOIN FETCH s.filme LEFT JOIN FETCH s.cinema WHERE s.ativa = true "
            + "AND s.dataHora > :agora ORDER BY s.dataHora, s.id")
    List<Sessao> findFuturas(@Param("agora") LocalDateTime agora);

    // candidatas a conflito de sala; SessaoService compara os horários
    // Uma sessão com as vendas pausadas continua ocupando a sala se alguém já comprou
    @Query("SELECT s FROM Sessao s JOIN FETCH s.filme WHERE s.cinema.id = :cinemaId "
            + "AND s.sala = :sala AND s.dataHora > :de AND s.dataHora < :ate AND (s.ativa = true OR EXISTS "
            + "(SELECT r.id FROM Reserva r WHERE r.sessao = s AND " + ReservaRepository.OCUPA_ASSENTO + ")) ORDER BY s.dataHora")
    List<Sessao> findOcupandoSala(@Param("cinemaId") Long cinemaId, @Param("sala") String sala,
                                  @Param("de") LocalDateTime de, @Param("ate") LocalDateTime ate,
                                  @Param("agora") LocalDateTime agora);

    /** Vendas de uma sessão; presentes conta as poltronas de quem passou pela entrada. */
    record Vendas(Long id, Long filmeId, String filme, Integer ano, String cinema, LocalDateTime dataHora, String sala, Boolean ativa, Integer capacidade,
                  Long ingressos, BigDecimal receita, Long presentes) {}

    // cinemaId 0 traz todos
    @Query("SELECT new com.cinemaapp.repository.SessaoRepository$Vendas(s.id, f.id, f.titulo, f.ano, c.nome, s.dataHora, s.sala, s.ativa, s.capacidade, "
            + "COALESCE(SUM(r.quantidade), 0L), COALESCE(SUM(r.valorTotal), 0), "
            + "COALESCE(SUM(CASE WHEN r.entradaEm IS NOT NULL THEN r.quantidade ELSE 0 END), 0L)) "
            + "FROM Sessao s JOIN s.filme f LEFT JOIN s.cinema c LEFT JOIN s.reservas r ON r.status = 'CONFIRMADA' "
            + "WHERE s.dataHora >= :de AND s.dataHora < :ate AND (:cinemaId = 0L OR c.id = :cinemaId) "
            + "GROUP BY s.id, f.id, f.titulo, f.ano, c.nome, s.dataHora, s.sala, s.ativa, s.capacidade ORDER BY s.dataHora, s.id")
    List<Vendas> somarVendas(@Param("de") LocalDateTime de, @Param("ate") LocalDateTime ate, @Param("cinemaId") Long cinemaId);

    @Query("SELECT DISTINCT s.sala FROM Sessao s WHERE s.cinema.id = :cinemaId")
    List<String> findSalas(@Param("cinemaId") Long cinemaId);

    // backfill: sessões antigas criadas antes do campo cinema existir
    List<Sessao> findByCinemaIsNull();
}
