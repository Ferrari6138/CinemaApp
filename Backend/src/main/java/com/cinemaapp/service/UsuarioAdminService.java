package com.cinemaapp.service;

import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.ReservaRepository;
import com.cinemaapp.repository.UsuarioRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ações de administradores sobre as contas de outros usuários. */
@Service
public class UsuarioAdminService {

    private final UsuarioRepository usuarioRepository;
    private final ReservaRepository reservaRepository;
    private final FindByIndexNameSessionRepository<? extends Session> logins;

    public UsuarioAdminService(UsuarioRepository usuarioRepository, ReservaRepository reservaRepository,
                               FindByIndexNameSessionRepository<? extends Session> logins) {
        this.usuarioRepository = usuarioRepository;
        this.reservaRepository = reservaRepository;
        this.logins = logins;
    }

    public List<Usuario> buscar(String q) {
        return usuarioRepository.search(q == null ? "" : q.trim());
    }

    public Map<Long, Long> reservasConfirmadasPorUsuario() {
        Map<Long, Long> totais = new HashMap<>();
        for (Object[] linha : reservaRepository.countConfirmadasPorUsuario()) {
            totais.put((Long) linha[0], (Long) linha[1]);
        }
        return totais;
    }

    @Transactional
    public Usuario definirAdmin(Long id, boolean admin, String emailDeQuemPediu) {
        Usuario usuario = outroUsuario(id, emailDeQuemPediu);
        usuario.setRole(admin ? "ADMIN" : "USER");
        encerrarLogins(usuario);
        return usuario;
    }

    @Transactional
    public Usuario definirBloqueio(Long id, boolean bloqueado, String emailDeQuemPediu) {
        Usuario usuario = outroUsuario(id, emailDeQuemPediu);
        usuario.setBloqueado(bloqueado);
        encerrarLogins(usuario);
        return usuario;
    }

    // Ninguém altera a própria conta por aqui: evita que o único administrador perca o acesso
    private Usuario outroUsuario(Long id, String emailDeQuemPediu) {
        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Usuário não encontrado."));
        if (usuario.getEmail().equals(emailDeQuemPediu)) {
            throw new IllegalArgumentException("Você não pode alterar a sua própria conta por aqui.");
        }
        return usuario;
    }

    // As permissões ficam guardadas no login; sem isto, a mudança só valeria no próximo
    private void encerrarLogins(Usuario usuario) {
        logins.findByPrincipalName(usuario.getEmail()).keySet().forEach(logins::deleteById);
    }
}
