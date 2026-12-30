package com.cinemaapp;

import com.cinemaapp.models.PasswordResetToken;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.PasswordResetTokenRepository;
import com.cinemaapp.repository.UsuarioRepository;
import com.cinemaapp.service.UsuarioAdminService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ContaTests {

    private static final String RESPOSTA_NEUTRA = "Se houver uma conta com este email, o link chega em alguns minutos.";

    @Autowired private MockMvc mvc;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private PasswordResetTokenRepository tokenRepository;
    @Autowired private UsuarioAdminService usuarioAdminService;
    @Autowired private PasswordEncoder passwordEncoder;
    @MockitoBean private JavaMailSender mailSender;

    private String emailNovo() {
        return UUID.randomUUID() + "@example.com";
    }

    private Usuario novoUsuario() {
        return usuarioRepository.save(
                new Usuario("Pessoa Teste", emailNovo(), passwordEncoder.encode("Antiga123")));
    }

    private List<PasswordResetToken> tokensDe(Usuario usuario) {
        return tokenRepository.findAll().stream()
                .filter(t -> t.getUsuario().getId().equals(usuario.getId()))
                .toList();
    }

    @Test
    void cadastroIgnoraRoleEIdEnviadosNaRequisicao() throws Exception {
        Usuario vitima = novoUsuario();
        String email = emailNovo();

        mvc.perform(post("/auth/register").with(csrf())
                        .param("id", vitima.getId().toString())
                        .param("role", "ADMIN")
                        .param("nome", "Invasor")
                        .param("email", email)
                        .param("senha", "Teste123"))
                .andExpect(redirectedUrl("/auth/login?registerSuccess=true"));

        Usuario criado = usuarioRepository.findByEmail(email).orElseThrow();
        assertThat(criado.getRole()).isEqualTo("USER");
        assertThat(criado.getId()).isNotEqualTo(vitima.getId());
        assertThat(usuarioRepository.findById(vitima.getId()).orElseThrow().getEmail())
                .isEqualTo(vitima.getEmail());
    }

    @Test
    void segundoPedidoDeRecuperacaoSubstituiOPrimeiroLink() throws Exception {
        Usuario usuario = novoUsuario();

        pedirRecuperacao(usuario).andExpect(flash().attributeExists("message"));
        String primeiro = tokensDe(usuario).get(0).getToken();
        pedirRecuperacao(usuario).andExpect(flash().attributeExists("message"));

        assertThat(tokensDe(usuario)).hasSize(1);
        String segundo = tokensDe(usuario).get(0).getToken();
        assertThat(segundo).isNotEqualTo(primeiro);

        redefinir(primeiro).andExpect(redirectedUrl("/auth/forgot-password"));
        redefinir(segundo).andExpect(redirectedUrl("/auth/login"));
        assertThat(tokensDe(usuario)).isEmpty();
        assertThat(passwordEncoder.matches("Nova1234",
                usuarioRepository.findById(usuario.getId()).orElseThrow().getSenha())).isTrue();
    }

    @Test
    void recuperacaoRespondeIgualComContaSemContaOuComEmailForaDoAr() throws Exception {
        Usuario usuario = novoUsuario();
        doThrow(new MailSendException("fora do ar")).when(mailSender).send(any(SimpleMailMessage.class));

        pedirRecuperacao(usuario)
                .andExpect(redirectedUrl("/auth/forgot-password"))
                .andExpect(flash().attribute("message", RESPOSTA_NEUTRA));
        assertThat(tokensDe(usuario)).isEmpty();

        mvc.perform(post("/auth/forgot-password").with(csrf()).param("email", emailNovo()))
                .andExpect(flash().attribute("message", RESPOSTA_NEUTRA));
    }

    @Test
    void bloquearDerrubaOLoginAbertoEImpedeNovoLogin() throws Exception {
        Usuario usuario = novoUsuario();
        Cookie login = entrar(usuario).andExpect(redirectedUrl("/filmes")).andReturn().getResponse().getCookie("CINEMA_SESSION");
        mvc.perform(get("/usuarios/perfil").cookie(login)).andExpect(status().isOk());

        usuarioAdminService.definirBloqueio(usuario.getId(), true, "admin@cinema.com");

        mvc.perform(get("/usuarios/perfil").cookie(login)).andExpect(status().is3xxRedirection());
        entrar(usuario).andExpect(redirectedUrl("/auth/login?error=true"));

        usuarioAdminService.definirBloqueio(usuario.getId(), false, "admin@cinema.com");
        entrar(usuario).andExpect(redirectedUrl("/filmes"));
    }

    @Test
    void perderOPerfilDeAdminValeImediatamente() throws Exception {
        Usuario usuario = novoUsuario();
        usuarioAdminService.definirAdmin(usuario.getId(), true, "admin@cinema.com");
        Cookie login = entrar(usuario).andReturn().getResponse().getCookie("CINEMA_SESSION");
        mvc.perform(get("/admin/usuarios").cookie(login)).andExpect(status().isOk());

        usuarioAdminService.definirAdmin(usuario.getId(), false, "admin@cinema.com");

        mvc.perform(get("/admin/usuarios").cookie(login)).andExpect(status().is3xxRedirection());
    }

    private ResultActions entrar(Usuario usuario) throws Exception {
        return mvc.perform(post("/auth/login").with(csrf()).param("username", usuario.getEmail()).param("password", "Antiga123"));
    }

    private ResultActions pedirRecuperacao(Usuario usuario) throws Exception {
        return mvc.perform(post("/auth/forgot-password").with(csrf()).param("email", usuario.getEmail()));
    }

    private ResultActions redefinir(String token) throws Exception {
        return mvc.perform(post("/auth/reset-password").with(csrf())
                .param("token", token).param("newPassword", "Nova1234"));
    }
}
