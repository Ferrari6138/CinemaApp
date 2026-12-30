package com.cinemaapp.controllers;

import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.UsuarioRepository;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.security.Principal;

/** Deixa a pessoa conectada disponível para o menu do topo em todas as páginas, inclusive a de erro. */
@ControllerAdvice
public class UsuarioNoTopo {

    private final UsuarioRepository usuarioRepository;

    public UsuarioNoTopo(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @ModelAttribute("user")
    public Usuario user(Principal principal) {
        if (principal == null) return null;
        try {
            return usuarioRepository.findByEmail(principal.getName()).orElse(null);
        } catch (DataAccessException e) {
            return null; // a página de erro precisa abrir mesmo com o banco fora do ar
        }
    }
}
