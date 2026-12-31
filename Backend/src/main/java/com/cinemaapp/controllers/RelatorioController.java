package com.cinemaapp.controllers;

import com.cinemaapp.repository.CinemaRepository;
import com.cinemaapp.service.RelatorioService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@Controller
@RequestMapping("/admin/relatorios")
@PreAuthorize("hasRole('ADMIN')")
public class RelatorioController {

    private final RelatorioService relatorioService;
    private final CinemaRepository cinemaRepository;
    private final UsuarioService usuarioService;

    public RelatorioController(RelatorioService relatorioService, CinemaRepository cinemaRepository, UsuarioService usuarioService) {
        this.relatorioService = relatorioService;
        this.cinemaRepository = cinemaRepository;
        this.usuarioService = usuarioService;
    }

    // Sem datas, os últimos 30 dias
    private static LocalDate inicio(LocalDate de, LocalDate ate) { return de != null ? de : fim(ate).minusDays(29); }
    private static LocalDate fim(LocalDate ate) { return ate != null ? ate : LocalDate.now(); }

    @GetMapping
    public String mostrar(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
                          @RequestParam(required = false) Long cinemaId,
                          @AuthenticationPrincipal UserDetails login, Model model) {
        model.addAttribute("user", usuarioService.findByEmail(login.getUsername()).orElse(null));
        model.addAttribute("cinemas", cinemaRepository.findAll());
        model.addAttribute("de", inicio(de, ate));
        model.addAttribute("ate", fim(ate));
        model.addAttribute("cinemaId", cinemaId);
        try {
            model.addAttribute("relatorio", relatorioService.montar(inicio(de, ate), fim(ate), cinemaId));
        } catch (IllegalArgumentException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "admin/relatorios";
    }

    @GetMapping("/planilha")
    public ResponseEntity<String> baixar(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
                                         @RequestParam(required = false) Long cinemaId) {
        String csv;
        try {
            csv = relatorioService.planilha(de, ate, cinemaId);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"vendas-" + de + "-a-" + ate + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body(csv);
    }
}
