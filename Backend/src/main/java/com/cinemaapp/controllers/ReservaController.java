package com.cinemaapp.controllers;

import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.service.MapaAssentos;
import com.cinemaapp.service.PixTesteService;
import com.cinemaapp.service.QrCodeService;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.SessaoService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.Duration;
import java.time.LocalDateTime;

@Controller
@RequestMapping("/reservas")
public class ReservaController {

    private final ReservaService reservaService;
    private final SessaoService sessaoService;
    private final UsuarioService usuarioService;
    private final PixTesteService pixTesteService;
    private final QrCodeService qrCodeService;
    private final String baseUrl;

    public ReservaController(ReservaService reservaService, SessaoService sessaoService, UsuarioService usuarioService,
                             PixTesteService pixTesteService, QrCodeService qrCodeService,
                             @Value("${app.base-url}") String baseUrl) {
        this.pixTesteService = pixTesteService;
        this.qrCodeService = qrCodeService;
        this.baseUrl = baseUrl;
        this.reservaService = reservaService;
        this.sessaoService = sessaoService;
        this.usuarioService = usuarioService;
    }

    private Usuario getUser(String email) {
        return usuarioService.findByEmail(email).orElse(null);
    }

    @GetMapping("/sessao/{sessaoId}")
    public String mostrarAssentos(@PathVariable Long sessaoId,
                                  @AuthenticationPrincipal UserDetails userDetails,
                                  Model model,
                                  RedirectAttributes ra) {
        Sessao sessao = sessaoService.findById(sessaoId).orElseThrow();
        if (!sessao.isAbertaParaReserva()) {
            ra.addFlashAttribute("error", "Esta sessão não está mais disponível para reservas.");
            return "redirect:/filmes/" + sessao.getFilme().getId();
        }
        model.addAttribute("user", getUser(userDetails.getUsername()));
        model.addAttribute("sessao", sessao);
        model.addAttribute("assentosDaSala", MapaAssentos.daSala(sessao.getCapacidade()));
        model.addAttribute("assentosOcupados", sessaoService.getAssentosOcupados(sessaoId));
        model.addAttribute("disponiveis", sessaoService.getAssentosDisponiveis(sessaoId));
        return "reservas/assentos";
    }

    @PostMapping("/nova")
    public String criarReserva(
            @RequestParam Long sessaoId,
            @RequestParam String assentos,
            @AuthenticationPrincipal UserDetails userDetails,
            RedirectAttributes ra) {
        try {
            Reserva reserva = reservaService.criarReserva(sessaoId, assentos, userDetails.getUsername());
            return "redirect:/reservas/" + reserva.getId() + "/pagamento";
        } catch (RuntimeException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/reservas/sessao/" + sessaoId;
        }
    }

    // A reserva, se pertencer a quem está logado (ou se for um administrador); senão, null
    private Reserva buscarPermitida(Long id, UserDetails userDetails) {
        Usuario usuario = getUser(userDetails.getUsername());
        Reserva reserva = reservaService.findById(id).orElse(null);
        if (usuario == null || reserva == null) return null;
        boolean isAdmin = "ADMIN".equals(usuario.getRole());
        return isAdmin || reserva.getUsuario().getId().equals(usuario.getId()) ? reserva : null;
    }

    private String naoEncontrada(RedirectAttributes ra) {
        ra.addFlashAttribute("error", "Reserva não encontrada.");
        return "redirect:/reservas/minhas";
    }

    @GetMapping("/{id}/pagamento")
    public String pagamento(@PathVariable Long id, @AuthenticationPrincipal UserDetails userDetails,
                            Model model, RedirectAttributes ra) {
        Reserva reserva = buscarPermitida(id, userDetails);
        if (reserva == null) return naoEncontrada(ra);
        if (reserva.isConfirmada()) return "redirect:/reservas/" + id + "/ingresso";
        if (!reserva.isAguardandoPagamento()) {
            ra.addFlashAttribute("error", "Esta reserva não está mais esperando pagamento. Escolha os assentos novamente.");
            return "redirect:/reservas/sessao/" + reserva.getSessao().getId();
        }
        String codigo = pixTesteService.gerarCodigo(reserva);
        model.addAttribute("user", getUser(userDetails.getUsername()));
        model.addAttribute("reserva", reserva);
        model.addAttribute("codigoPix", codigo);
        model.addAttribute("qrCode", qrCodeService.gerarSvg(codigo));
        model.addAttribute("segundos", Math.max(0, Duration.between(LocalDateTime.now(), reserva.getExpiraEm()).toSeconds()));
        return "reservas/pagamento";
    }

    @PostMapping("/{id}/pagamento/simular")
    public String simularPagamento(@PathVariable Long id, @AuthenticationPrincipal UserDetails userDetails,
                                   RedirectAttributes ra) {
        Reserva reserva = buscarPermitida(id, userDetails);
        if (reserva == null) return naoEncontrada(ra);
        try {
            reservaService.confirmarPagamento(id);
        } catch (RuntimeException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/reservas/sessao/" + reserva.getSessao().getId();
        }
        ra.addFlashAttribute("success", "Pagamento de teste aprovado. Bom filme!");
        return "redirect:/reservas/" + id + "/ingresso";
    }

    @GetMapping("/{id}/ingresso")
    public String ingresso(@PathVariable Long id, @AuthenticationPrincipal UserDetails userDetails,
                           Model model, RedirectAttributes ra) {
        if (buscarPermitida(id, userDetails) == null) return naoEncontrada(ra);
        try {
            Reserva reserva = reservaService.comIngresso(id);
            model.addAttribute("user", getUser(userDetails.getUsername()));
            model.addAttribute("reserva", reserva);
            model.addAttribute("qrCode", qrCodeService.gerarSvg(baseUrl + "/ingressos/" + reserva.getCodigoIngresso()));
            return "reservas/ingresso";
        } catch (RuntimeException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/reservas/minhas";
        }
    }

    @GetMapping("/minhas")
    public String minhasReservas(@AuthenticationPrincipal UserDetails userDetails, Model model) {
        model.addAttribute("user", getUser(userDetails.getUsername()));
        model.addAttribute("reservas", reservaService.findReservasAtivasByEmail(userDetails.getUsername()));
        return "reservas/list";
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/usuario/{usuarioId}")
    public String reservasPorUsuario(@PathVariable Long usuarioId,
                                     @AuthenticationPrincipal UserDetails userDetails,
                                     Model model) {
        model.addAttribute("user", getUser(userDetails.getUsername()));
        model.addAttribute("reservas", reservaService.findByUsuarioId(usuarioId));
        return "reservas/list";
    }

    @PostMapping("/{id}/cancelar")
    public String cancelarReserva(@PathVariable Long id,
                                  @AuthenticationPrincipal UserDetails userDetails,
                                  RedirectAttributes ra) {
        if (buscarPermitida(id, userDetails) == null) return naoEncontrada(ra);
        try {
            reservaService.cancelarReserva(id);
            ra.addFlashAttribute("success", "Reserva cancelada.");
        } catch (RuntimeException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/reservas/minhas";
    }
}
