package com.cinemaapp.controllers;

import com.cinemaapp.service.GeneroService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.function.Supplier;

@Controller
@RequestMapping("/admin/generos")
@PreAuthorize("hasRole('ADMIN')")
public class GeneroController {

    private final GeneroService generoService;
    private final UsuarioService usuarioService;

    public GeneroController(GeneroService generoService, UsuarioService usuarioService) {
        this.generoService = generoService;
        this.usuarioService = usuarioService;
    }

    @GetMapping
    public String listar(@AuthenticationPrincipal UserDetails login, Model model) {
        model.addAttribute("user", usuarioService.findByEmail(login.getUsername()).orElse(null));
        model.addAttribute("generos", generoService.comTotais());
        return "admin/generos";
    }

    @PostMapping
    public String criar(@RequestParam String nome, RedirectAttributes ra) {
        return fazer(ra, () -> { generoService.criar(nome); return "Gênero criado."; });
    }

    @PostMapping("/{id}")
    public String renomear(@PathVariable Long id, @RequestParam String nome, RedirectAttributes ra) {
        return fazer(ra, () -> { generoService.renomear(id, nome); return "Gênero renomeado."; });
    }

    @PostMapping("/{id}/deletar")
    public String excluir(@PathVariable Long id, RedirectAttributes ra) {
        return fazer(ra, () -> { generoService.excluir(id); return "Gênero excluído."; });
    }

    @PostMapping("/juntar")
    public String juntar(@RequestParam Long de, @RequestParam Long para, RedirectAttributes ra) {
        return fazer(ra, () -> "Gêneros juntados. Filmes atualizados: " + generoService.juntar(de, para) + ".");
    }

    private static String fazer(RedirectAttributes ra, Supplier<String> acao) {
        try {
            ra.addFlashAttribute("success", acao.get());
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/generos";
    }
}
