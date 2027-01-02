package com.cinemaapp.config;

import com.cinemaapp.security.CustomUserDetailsService;
import com.cinemaapp.security.LimiteDeLogin;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final CustomUserDetailsService userDetailsService;

    public SecurityConfig(CustomUserDetailsService userDetailsService) {
        this.userDetailsService = userDetailsService;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, LimiteDeLogin limite) throws Exception {
        // volta para a página que pediu o login; sem uma, vai para a programação
        SavedRequestAwareAuthenticationSuccessHandler aoEntrar = new SavedRequestAwareAuthenticationSuccessHandler();
        aoEntrar.setDefaultTargetUrl("/filmes");

        AntPathRequestMatcher envioDoLogin = new AntPathRequestMatcher("/auth/login", "POST");
        OncePerRequestFilter barrarExcesso = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain) throws ServletException, IOException {
                if (envioDoLogin.matches(request)
                        && limite.bloqueado(request.getParameter("username"), request.getRemoteAddr())) {
                    response.sendRedirect(request.getContextPath() + "/auth/login?espera=true");
                    return;
                }
                chain.doFilter(request, response);
            }
        };

        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/uploads/**", "/css/**", "/js/**", "/fontes/**", "/licencas/**", "/favicon.svg", "/favicon.ico", "/sw.js", "/manifest.json", "/sem-internet.html").permitAll()
                .requestMatchers("/auth/**", "/error").permitAll()
                // qualquer pessoa vê a programação e a sala; só é preciso entrar para comprar
                .requestMatchers(HttpMethod.GET, "/", "/filmes", "/filmes/{id:\\d+}", "/filmes/em-breve", "/reservas/sessao/{id:\\d+}", "/privacidade").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/", "/filmes", "/filmes/{id:\\d+}", "/filmes/em-breve", "/reservas/sessao/{id:\\d+}", "/privacidade").permitAll()
                // grupos de amigos: quem tem o convite participa, com ou sem conta
                .requestMatchers(HttpMethod.POST, "/juntos", "/juntos/{codigo}", "/juntos/{codigo}/entrar", "/juntos/{codigo}/sair").permitAll()
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers("/sessoes/**").hasRole("ADMIN")
                .anyRequest().authenticated()
            )
            // só JSON, e nada ali usa o cookie da conta: um site de fora não ganha nada forjando o pedido
            .csrf(csrf -> csrf.ignoringRequestMatchers("/juntos", "/juntos/**"))
            .formLogin(form -> form
                .loginPage("/auth/login")
                .loginProcessingUrl("/auth/login")
                .successHandler((request, response, login) -> {
                    limite.registrarAcerto(request.getParameter("username"), request.getRemoteAddr());
                    aoEntrar.onAuthenticationSuccess(request, response, login);
                })
                .failureHandler((request, response, erro) -> {
                    limite.registrarErro(request.getParameter("username"), request.getRemoteAddr());
                    response.sendRedirect(request.getContextPath() + "/auth/login?error=true");
                })
                .permitAll()
            )
            .logout(logout -> logout
                .logoutUrl("/auth/logout")
                .logoutSuccessUrl("/auth/login?logout=true")
                .invalidateHttpSession(true)
                .deleteCookies("CINEMA_SESSION")
                .permitAll()
            )
            .addFilterBefore(barrarExcesso, UsernamePasswordAuthenticationFilter.class)
            .headers(headers -> headers
                // só roda código e estilo servidos pelo próprio site
                .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'; "
                        + "img-src 'self' data: https://image.tmdb.org; object-src 'none'; base-uri 'self'; "
                        + "form-action 'self'; frame-ancestors 'none'"))
                .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN))
                .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=(), payment=()"))
            );

        return http.build();
    }

    @Bean
    public DaoAuthenticationProvider daoAuthenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
