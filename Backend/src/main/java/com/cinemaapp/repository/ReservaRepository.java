package com.cinemaapp.repository;

import com.cinemaapp.models.Reserva;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ReservaRepository extends JpaRepository<Reserva, Long> {

    // Uma reserva pendente só segura os assentos até vencer
    String OCUPA_ASSENTO = "(r.status = 'CONFIRMADA' OR (r.status = 'PENDENTE' AND r.expiraEm > :agora))";

    @EntityGraph(attributePaths = {"sessao", "sessao.filme"})
    List<Reserva> findByUsuarioId(Long usuarioId);

    // confirmadas e as que ainda podem ser pagas
    @EntityGraph(attributePaths = {"sessao", "sessao.filme"})
    @Query("SELECT r FROM Reserva r WHERE r.usuario.id = :usuarioId AND " + OCUPA_ASSENTO
            + " ORDER BY r.dataReserva DESC")
    List<Reserva> findAtivasByUsuarioId(@Param("usuarioId") Long usuarioId, @Param("agora") LocalDateTime agora);

    @EntityGraph(attributePaths = {"sessao", "sessao.filme", "sessao.cinema", "usuario"})
    @Query("SELECT r FROM Reserva r WHERE r.id = :id")
    Optional<Reserva> findCompletaById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"sessao", "sessao.filme", "sessao.cinema", "usuario"})
    Optional<Reserva> findByCodigoIngresso(String codigoIngresso);

    @Query("SELECT r.sessao.id FROM Reserva r WHERE r.id = :id")
    Optional<Long> findSessaoId(@Param("id") Long id);

    @EntityGraph(attributePaths = {"sessao", "sessao.filme", "usuario"})
    List<Reserva> findAll();

    // busca em minúsculas; texto e situação vazios não filtram
    @EntityGraph(attributePaths = {"sessao", "sessao.filme", "usuario"})
    @Query("SELECT r FROM Reserva r WHERE (:busca = '' OR LOCATE(:busca, LOWER(r.usuario.nome)) > 0 "
            + "OR LOCATE(:busca, LOWER(r.usuario.email)) > 0 OR LOCATE(:busca, LOWER(r.sessao.filme.titulo)) > 0 "
            + "OR LOWER(r.codigoIngresso) = :busca) AND (:situacao = '' "
            + "OR (:situacao = 'espera' AND r.status = 'PENDENTE' AND r.expiraEm > :agora) "
            + "OR (:situacao = 'confirmada' AND r.status = 'CONFIRMADA' AND r.entradaEm IS NULL) "
            + "OR (:situacao = 'utilizada' AND r.status = 'CONFIRMADA' AND r.entradaEm IS NOT NULL) "
            + "OR (:situacao = 'cancelada' AND r.status = 'CANCELADA') "
            + "OR (:situacao = 'expirada' AND (r.status = 'EXPIRADA' OR (r.status = 'PENDENTE' AND r.expiraEm <= :agora)))) "
            + "ORDER BY r.dataReserva DESC, r.id DESC")
    Page<Reserva> buscar(@Param("busca") String busca, @Param("situacao") String situacao,
                         @Param("agora") LocalDateTime agora, Pageable pagina);

    @EntityGraph(attributePaths = {"sessao", "sessao.filme", "usuario"})
    List<Reserva> findTop10ByOrderByDataReservaDesc();

    @Query("SELECT r FROM Reserva r WHERE r.sessao.id = :sessaoId AND " + OCUPA_ASSENTO)
    List<Reserva> findAtivasBySessaoId(@Param("sessaoId") Long sessaoId, @Param("agora") LocalDateTime agora);

    @Query("SELECT COUNT(r) FROM Reserva r WHERE r.sessao.id = :sessaoId AND " + OCUPA_ASSENTO)
    long countAtivasBySessaoId(@Param("sessaoId") Long sessaoId, @Param("agora") LocalDateTime agora);

    @Query("SELECT COUNT(r) FROM Reserva r WHERE r.sessao.filme.id = :filmeId AND " + OCUPA_ASSENTO)
    long countAtivasByFilmeId(@Param("filmeId") Long filmeId, @Param("agora") LocalDateTime agora);

    List<Reserva> findBySessaoIdAndUsuarioIdAndStatus(Long sessaoId, Long usuarioId, String status);

    @Query("SELECT r FROM Reserva r WHERE r.sessao.id = :sessaoId AND r.usuario.email = :email AND r.status = 'PENDENTE'")
    List<Reserva> findPendentes(@Param("sessaoId") Long sessaoId, @Param("email") String email);

    // números do painel
    @Query("SELECT COALESCE(SUM(r.quantidade), 0) FROM Reserva r WHERE r.status = 'CONFIRMADA'")
    long sumPoltronasVendidas();

    @Query("SELECT r.sessao.id, SUM(r.quantidade) FROM Reserva r WHERE r.sessao.dataHora > :agora AND " + OCUPA_ASSENTO
            + " GROUP BY r.sessao.id")
    List<Object[]> somarOcupacaoPorSessao(@Param("agora") LocalDateTime agora);

    @Query("SELECT COALESCE(SUM(r.quantidade), 0) FROM Reserva r WHERE r.status = 'CONFIRMADA' "
            + "AND r.sessao.dataHora > :agora AND r.sessao.dataHora <= :ate")
    long contarPessoasEntre(@Param("agora") LocalDateTime agora, @Param("ate") LocalDateTime ate);

    @Query("SELECT f.titulo, SUM(r.valorTotal) FROM Reserva r JOIN r.sessao s JOIN s.filme f WHERE r.status = 'CONFIRMADA' "
            + "GROUP BY f.id, f.titulo ORDER BY SUM(r.valorTotal) DESC")
    List<Object[]> somarReceitaPorFilme(Pageable pagina);

    @Query("SELECT r.dataReserva FROM Reserva r WHERE r.status = 'CONFIRMADA' AND r.dataReserva >= :desde")
    List<LocalDateTime> findDatasDesde(@Param("desde") LocalDateTime desde);

    @Modifying
    @Query("UPDATE Reserva r SET r.status = 'EXPIRADA' WHERE r.status = 'PENDENTE' AND r.expiraEm <= :agora")
    int marcarExpiradas(@Param("agora") LocalDateTime agora);

    // pares [id do usuário, total de reservas confirmadas]
    @Query("SELECT r.usuario.id, COUNT(r) FROM Reserva r WHERE r.status = 'CONFIRMADA' GROUP BY r.usuario.id")
    List<Object[]> countConfirmadasPorUsuario();

    @Query("SELECT COUNT(r) FROM Reserva r WHERE r.status = 'CONFIRMADA'")
    Long countConfirmadas();

    @Query("SELECT COALESCE(SUM(r.valorTotal), 0) FROM Reserva r WHERE r.status = 'CONFIRMADA'")
    BigDecimal sumReceita();

    @Query("SELECT COALESCE(SUM(r.quantidade), 0) FROM Reserva r WHERE r.sessao.id = :sessaoId AND " + OCUPA_ASSENTO)
    Integer countAssentosOcupados(@Param("sessaoId") Long sessaoId, @Param("agora") LocalDateTime agora);
}
