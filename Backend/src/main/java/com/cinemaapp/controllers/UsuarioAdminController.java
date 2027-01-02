package com.cinemaapp.controllers;

import com.cinemaapp.models.Usuario;
import com.cinemaapp.service.UsuarioAdminService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.util.function.Supplier;

@Controller
@RequestMapping("/admin/usuarios")
@PreAuthorize("hasRole('ADMIN')")
public class UsuarioAdminController {

    private final UsuarioAdminService usuarioAdminService;
    private final UsuarioService usuarioService;

    public UsuarioAdminController(UsuarioAdminService usuarioAdminService, UsuarioService usuarioService) {
        this.usuarioAdminService = usuarioAdminService;
        this.usuarioService = usuarioService;
    }

    @GetMapping
    public String listar(@RequestParam(required = false) String busca, @RequestParam(defaultValue = "1") int pagina, Principal principal, Model model) {
        model.addAttribute("user", usuarioService.findByEmail(principal.getName()).orElse(null));
        Page<Usuario> usuarios = usuarioAdminService.buscar(busca, pagina);
        model.addAttribute("usuarios", usuarios.getContent());
        model.addAttribute("paginas", usuarios);
        model.addAttribute("totalReservas", usuarioAdminService.reservasConfirmadasPorUsuario());
        model.addAttribute("busca", busca);
        return "admin/usuarios/list";
    }

    @PostMapping("/{id}/admin")
    public String definirAdmin(@PathVariable Long id, @RequestParam boolean valor,
                               Principal principal, RedirectAttributes ra) {
        return executar(ra, () -> usuarioAdminService.definirAdmin(id, valor, principal.getName()),
                valor ? " agora é administrador." : " não é mais administrador.");
    }

    @PostMapping("/{id}/bloqueio")
    public String definirBloqueio(@PathVariable Long id, @RequestParam boolean valor,
                                  Principal principal, RedirectAttributes ra) {
        return executar(ra, () -> usuarioAdminService.definirBloqueio(id, valor, principal.getName()),
                valor ? " foi bloqueado e não consegue mais entrar." : " foi desbloqueado.");
    }

    private String executar(RedirectAttributes ra, Supplier<Usuario> acao, String resultado) {
        try {
            ra.addFlashAttribute("success", acao.get().getNome() + resultado);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/usuarios";
    }
}
