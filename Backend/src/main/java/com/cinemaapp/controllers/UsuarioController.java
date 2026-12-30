package com.cinemaapp.controllers;

import com.cinemaapp.models.Usuario;
import com.cinemaapp.security.LoginsAtivos;
import com.cinemaapp.service.ContaService;
import com.cinemaapp.service.ImagemService;
import com.cinemaapp.service.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import java.security.Principal;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


@Controller
@RequestMapping("/usuarios")
public class UsuarioController {

    private final UsuarioService usuarioService;
    private final PasswordEncoder passwordEncoder;

    private final ImagemService imagemService;
    private final ContaService contaService;
    private final LoginsAtivos logins;

    public UsuarioController(UsuarioService usuarioService, PasswordEncoder passwordEncoder,
                             ImagemService imagemService, ContaService contaService,
                             LoginsAtivos logins) {
        this.logins = logins;
        this.imagemService = imagemService;
        this.contaService = contaService;
        this.usuarioService = usuarioService;
        this.passwordEncoder = passwordEncoder;
    }

    private Usuario getAuthenticatedUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return usuarioService.findByEmail(auth.getName()).orElse(null);
    }

    @GetMapping("/perfil")
    public String perfil(Model model) {
        Usuario usuario = getAuthenticatedUser();
        if (usuario == null) return "redirect:/auth/login";
        model.addAttribute("user", usuario);
        return "usuarios/perfil";
    }

    @GetMapping("/configuracoes")
    public String configuracoes(Model model) {
        Usuario usuario = getAuthenticatedUser();
        if (usuario == null) return "redirect:/auth/login";
        model.addAttribute("user", usuario);
        return "usuarios/configuracoes";
    }

    @PostMapping("/configuracoes/avatar")
    public String atualizarAvatar(@RequestParam("avatar") MultipartFile file, RedirectAttributes ra) {
        Usuario usuario = getAuthenticatedUser();
        if (usuario == null) return "redirect:/auth/login";
        if (file.isEmpty()) {
            ra.addFlashAttribute("error", "Selecione uma imagem.");
            return "redirect:/usuarios/configuracoes";
        }
        try {
            String antiga = usuario.getAvatar();
            usuario.setAvatar(imagemService.salvar(file));
            usuarioService.save(usuario);
            imagemService.apagar(antiga);
            ra.addFlashAttribute("success", "Foto atualizada.");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/usuarios/configuracoes";
        }
        return "redirect:/usuarios/perfil";
    }

    @PostMapping("/configuracoes/senha")
    public String atualizarSenha(
            @RequestParam("senhaAtual") String senhaAtual,
            @RequestParam("novaSenha") String novaSenha,
            @RequestParam("confirmaSenha") String confirmaSenha,
            HttpServletRequest request,
            RedirectAttributes ra) {
        Usuario usuario = getAuthenticatedUser();
        if (usuario == null) return "redirect:/auth/login";
        if (!passwordEncoder.matches(senhaAtual, usuario.getSenha())) {
            ra.addFlashAttribute("error", "Senha atual incorreta.");
            return "redirect:/usuarios/configuracoes";
        }
        if (!novaSenha.equals(confirmaSenha)) {
            ra.addFlashAttribute("error", "As senhas não coincidem.");
            return "redirect:/usuarios/configuracoes";
        }
        if (!novaSenha.matches("^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z]).{6,}$")) {
            ra.addFlashAttribute("error", "A senha deve conter letras maiúsculas, minúsculas e números.");
            return "redirect:/usuarios/configuracoes";
        }
        usuarioService.atualizarSenha(usuario, novaSenha);
        logins.encerrarOutros(usuario.getEmail(), request.getSession().getId());
        ra.addFlashAttribute("success", "Senha trocada. Os outros aparelhos conectados à sua conta saíram.");
        return "redirect:/usuarios/perfil";
    }

    @GetMapping("/meus-dados")
    public ResponseEntity<Map<String, Object>> meusDados(Principal principal) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"meus-dados-cinemaapp.json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(contaService.exportar(principal.getName()));
    }

    @PostMapping("/excluir-conta")
    public String excluirConta(@RequestParam String senha, Principal principal, HttpServletRequest request,
                               HttpServletResponse response, RedirectAttributes ra) {
        try {
            contaService.excluir(principal.getName(), senha);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/usuarios/configuracoes";
        }
        new SecurityContextLogoutHandler().logout(request, response, SecurityContextHolder.getContext().getAuthentication());
        return "redirect:/auth/login?contaExcluida=true";
    }
}
