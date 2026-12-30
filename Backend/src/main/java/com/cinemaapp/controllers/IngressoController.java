package com.cinemaapp.controllers;

import com.cinemaapp.models.Reserva;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.time.LocalDate;

/** Conferência dos ingressos na entrada. O QR Code do ingresso abre /ingressos/{codigo}. */
@Controller
@RequestMapping("/ingressos")
@PreAuthorize("hasRole('ADMIN')")
public class IngressoController {

    private final ReservaService reservaService;
    private final UsuarioService usuarioService;

    public IngressoController(ReservaService reservaService, UsuarioService usuarioService) {
        this.reservaService = reservaService;
        this.usuarioService = usuarioService;
    }

    @GetMapping
    public String digitar(@RequestParam(required = false) String codigo, Principal principal, Model model) {
        return conferir(codigo, principal, model);
    }

    @GetMapping("/{codigo}")
    public String conferir(@PathVariable String codigo, Principal principal, Model model) {
        model.addAttribute("user", usuarioService.findByEmail(principal.getName()).orElse(null));
        model.addAttribute("codigo", codigo);
        if (codigo != null && !codigo.isBlank()) {
            Reserva reserva = reservaService.findByIngresso(codigo).orElse(null);
            model.addAttribute("reserva", reserva);
            model.addAttribute("outroDia", reserva != null
                    && !reserva.getSessao().getDataHora().toLocalDate().equals(LocalDate.now()));
        }
        return "ingressos/conferir";
    }

    @PostMapping("/{codigo}/entrada")
    public String registrarEntrada(@PathVariable String codigo, RedirectAttributes ra) {
        try {
            reservaService.registrarEntrada(codigo);
            ra.addFlashAttribute("success", "Entrada registrada.");
        } catch (RuntimeException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/ingressos/" + codigo;
    }
}
