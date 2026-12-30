package com.cinemaapp.controllers;

import com.cinemaapp.models.Usuario;
import com.cinemaapp.service.PasswordResetService;
import com.cinemaapp.service.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mail.MailException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


@Controller
@RequestMapping("/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final UsuarioService usuarioService;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetService passwordResetService;

    public AuthController(UsuarioService usuarioService, PasswordResetService passwordResetService, PasswordEncoder passwordEncoder) {
        this.usuarioService = usuarioService;
        this.passwordResetService = passwordResetService;
        this.passwordEncoder = passwordEncoder;
    }

    // Só os campos do formulário podem vir da requisição. Sem isto, um POST com "role" ou
    // "id" criaria um administrador ou sobrescreveria a conta de outro usuário.
    @InitBinder("usuario")
    public void initBinder(WebDataBinder binder) {
        binder.setAllowedFields("nome", "email", "senha");
    }

    // Exibe o formulário de login
    @GetMapping("/login")
    public String showLoginForm(
            @RequestParam(required = false) Boolean error,
            @RequestParam(required = false) Boolean logout,
            @RequestParam(required = false) Boolean registerSuccess,
            @RequestParam(required = false) Boolean espera,
            @RequestParam(required = false) Boolean contaExcluida,
            Model model) {

        if (Boolean.TRUE.equals(error)) {
            model.addAttribute("error", "Email ou senha incorretos, ou conta bloqueada.");
        }

        if (Boolean.TRUE.equals(logout)) {
            model.addAttribute("message", "Você saiu da sua conta.");
        }

        if (Boolean.TRUE.equals(registerSuccess)) {
            model.addAttribute("message", "Conta criada. Agora é só entrar.");
        }
        if (Boolean.TRUE.equals(espera)) {
            model.addAttribute("error", "Muitas tentativas seguidas. Espere 10 minutos ou recupere a sua senha.");
        }
        if (Boolean.TRUE.equals(contaExcluida)) {
            model.addAttribute("message", "Sua conta foi excluída e seus dados pessoais foram apagados.");
        }

        return "auth/login";
    }

    // Exibe o formulário de registro
    @GetMapping("/register")
    public String showRegisterForm(Model model) {
        model.addAttribute("usuario", new Usuario());
        return "auth/register";
    }

    // Processa o registro do usuário
    @PostMapping("/register")
    public String processRegistration(
            @Valid @ModelAttribute("usuario") Usuario usuario,
            BindingResult result,
            RedirectAttributes redirectAttributes,
            Model model) {

        // Validação básica do formulário
        if (result.hasErrors()) {
            model.addAttribute("usuario", usuario);
            return "auth/register";
        }

        // Validação da complexidade da senha
        if (!usuario.getSenha().matches("^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z]).{6,}$")) {
            result.rejectValue("senha", "error.usuario", "A senha deve conter letras maiúsculas, minúsculas e números");
            model.addAttribute("usuario", usuario);
            return "auth/register";
        }

        try {
            // Verifica se o usuário já existe
            if (usuarioService.findByEmail(usuario.getEmail()).isPresent()) {
                result.rejectValue("email", "error.usuario", "Este email já está cadastrado.");
                model.addAttribute("usuario", usuario);
                return "auth/register";
            }

            // Garante a criptografia da senha antes de registrar
            String senhaCriptografada = passwordEncoder.encode(usuario.getSenha());
            usuario.setSenha(senhaCriptografada);

            // Cadastro público sempre cria usuário comum
            usuario.setRole("USER");

            usuarioService.save(usuario);

            // Mensagem de sucesso
            redirectAttributes.addFlashAttribute("success", "Registro realizado com sucesso! Faça login.");
            return "redirect:/auth/login?registerSuccess=true";

        } catch (DataIntegrityViolationException e) {
            // Trata erros de duplicidade (email já cadastrado)
            redirectAttributes.addFlashAttribute("error", "Email já está cadastrado.");
            redirectAttributes.addFlashAttribute("usuario", usuario);
            return "redirect:/auth/register";
        } catch (Exception e) {
            // Trata outros erros
            log.error("Falha no cadastro", e);
            redirectAttributes.addFlashAttribute("error", "Não foi possível criar a conta agora. Tente novamente.");
            redirectAttributes.addFlashAttribute("usuario", usuario);
            return "redirect:/auth/register";
        }
    }

    // Realiza o logout do usuário
    @PostMapping("/logout")
    public String logout(HttpServletRequest request, HttpServletResponse response) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null) {
            new SecurityContextLogoutHandler().logout(request, response, auth);
        }
        return "redirect:/auth/login?logout=true";
    }

    // Exibe o formulário de recuperação de senha
    @GetMapping("/forgot-password")
    public String showForgotPasswordForm() {
        return "auth/forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgotPassword(@RequestParam("email") String email, RedirectAttributes redirectAttributes) {
        usuarioService.findByEmail(email).ifPresent(usuario -> {
            try {
                passwordResetService.sendResetLink(usuario);
            } catch (MailException e) {
                log.error("Falha ao enviar o e-mail de recuperação de senha", e);
            }
        });
        // A resposta é sempre a mesma: assim a tela não revela quem tem conta no site
        redirectAttributes.addFlashAttribute("message",
                "Se houver uma conta com este email, o link chega em alguns minutos.");
        return "redirect:/auth/forgot-password";
    }

    @GetMapping("/reset-password")
    public String resetPassword(@RequestParam("token") String token, Model model) {
        model.addAttribute("token", token);
        return "auth/reset-password";
    }

    @PostMapping("/reset-password")
    public String processResetPassword(@RequestParam("token") String token,
                                       @RequestParam("newPassword") String newPassword,
                                       RedirectAttributes redirectAttributes) {
        if (!newPassword.matches("^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z]).{6,}$")) {
            redirectAttributes.addFlashAttribute("error",
                    "A senha deve conter letras maiúsculas, minúsculas e números, com no mínimo 6 caracteres.");
            redirectAttributes.addAttribute("token", token);
            return "redirect:/auth/reset-password";
        }
        if (passwordResetService.updatePassword(token, newPassword)) {
            redirectAttributes.addFlashAttribute("message", "Senha atualizada com sucesso!");
            return "redirect:/auth/login";
        } else {
            redirectAttributes.addFlashAttribute("error", "Token inválido ou expirado.");
            return "redirect:/auth/forgot-password";
        }
    }

}
