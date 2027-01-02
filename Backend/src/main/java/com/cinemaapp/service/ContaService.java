package com.cinemaapp.service;

import com.cinemaapp.models.Avaliacao;
import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.PasswordResetTokenRepository;
import com.cinemaapp.repository.AvaliacaoRepository;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.UsuarioRepository;
import com.cinemaapp.security.LoginsAtivos;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Direitos da pessoa sobre os próprios dados (LGPD): levar uma cópia e excluir a conta. */
@Service
public class ContaService {

    private final UsuarioRepository usuarioRepository;
    private final ReservaRepository reservaRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final AvaliacaoRepository avaliacaoRepository;
    private final FilmeRepository filmeRepository;
    private final PasswordEncoder passwordEncoder;
    private final ImagemService imagemService;
    private final LoginsAtivos logins;

    public ContaService(UsuarioRepository usuarioRepository, ReservaRepository reservaRepository,
                        PasswordResetTokenRepository tokenRepository, PasswordEncoder passwordEncoder,
                        ImagemService imagemService, LoginsAtivos logins,
                        AvaliacaoRepository avaliacaoRepository, FilmeRepository filmeRepository) {
        this.avaliacaoRepository = avaliacaoRepository;
        this.filmeRepository = filmeRepository;
        this.usuarioRepository = usuarioRepository;
        this.reservaRepository = reservaRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.imagemService = imagemService;
        this.logins = logins;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> exportar(String email) {
        Usuario u = usuarioRepository.findByEmail(email).orElseThrow();
        Map<String, Object> dados = new LinkedHashMap<>();
        dados.put("nome", u.getNome());
        dados.put("email", u.getEmail());
        dados.put("perfil", u.getRole());
        dados.put("notas", avaliacaoRepository.findByUsuarioId(u.getId()).stream().map(this::resumir).toList());
        dados.put("reservas", reservaRepository.findByUsuarioId(u.getId()).stream().map(this::resumir).toList());
        return dados;
    }

    private Map<String, Object> resumir(Avaliacao a) {
        return Map.of("filme", filmeRepository.findById(a.getFilmeId()).map(Filme::getTitulo).orElse(""), "nota", a.getNota());
    }

    private Map<String, Object> resumir(Reserva r) {
        Map<String, Object> linha = new LinkedHashMap<>();
        linha.put("filme", r.getSessao().getFilme().getTitulo());
        linha.put("sessao", r.getSessao().getDataHora().toString());
        linha.put("sala", r.getSessao().getSala());
        linha.put("poltronas", r.getAssentos());
        linha.put("valor", r.getValorTotal());
        linha.put("situacao", r.getSituacao());
        linha.put("feitaEm", String.valueOf(r.getDataReserva()));
        return linha;
    }

    /**
     * Exclui a conta. As vendas já feitas continuam no histórico do cinema, mas sem nada que
     * identifique a pessoa; as reservas de sessões que ainda não aconteceram são canceladas.
     */
    @Transactional
    public void excluir(String email, String senha) {
        Usuario u = usuarioRepository.findByEmail(email).orElseThrow();
        if (!passwordEncoder.matches(senha, u.getSenha())) {
            throw new IllegalArgumentException("Senha incorreta. A conta não foi excluída.");
        }
        if ("ADMIN".equals(u.getRole())) {
            throw new IllegalArgumentException("Contas de administrador não podem ser excluídas por aqui. "
                    + "Peça a outro administrador para remover o seu perfil primeiro.");
        }
        LocalDateTime agora = LocalDateTime.now();
        List<Reserva> ativas = reservaRepository.findAtivasByUsuarioId(u.getId(), agora);
        for (Reserva r : ativas) {
            if (r.isCancelavel() && r.getSessao().getDataHora().isAfter(agora)) r.setStatus("CANCELADA");
        }
        avaliacaoRepository.deleteByUsuarioId(u.getId());
        tokenRepository.deleteByUsuario(u);
        imagemService.apagar(u.getAvatar());
        u.setNome("Conta excluída");
        u.setEmail("excluida-" + u.getId() + "@conta.invalid");
        u.setSenha(passwordEncoder.encode(UUID.randomUUID().toString()));
        u.setAvatar(null);
        u.setBloqueado(true);
        logins.encerrar(email);
    }
}
