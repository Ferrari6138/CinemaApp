package com.cinemaapp.controllers;

import com.cinemaapp.models.Reserva;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.service.LugaresAcessiveis;
import com.cinemaapp.service.MapaAssentos;
import com.cinemaapp.service.PixTesteService;
import com.cinemaapp.service.QrCodeService;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.SessaoService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import com.cinemaapp.service.AvaliacaoService;
import org.springframework.dao.DataIntegrityViolationException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Set;

@Controller
@RequestMapping("/reservas")
public class ReservaController {

    private final ReservaService reservaService;
    private final SessaoService sessaoService;
    private final UsuarioService usuarioService;
    private final LugaresAcessiveis lugaresAcessiveis;
    private final AvaliacaoService avaliacaoService;
    private final PixTesteService pixTesteService;
    private final QrCodeService qrCodeService;
    private final String baseUrl;

    public ReservaController(ReservaService reservaService, SessaoService sessaoService, UsuarioService usuarioService,
                             PixTesteService pixTesteService, QrCodeService qrCodeService,
                             LugaresAcessiveis lugaresAcessiveis, AvaliacaoService avaliacaoService,
                             @Value("${app.base-url}") String baseUrl) {
        this.avaliacaoService = avaliacaoService;
        this.pixTesteService = pixTesteService;
        this.qrCodeService = qrCodeService;
        this.baseUrl = baseUrl;
        this.lugaresAcessiveis = lugaresAcessiveis;
        this.reservaService = reservaService;
        this.sessaoService = sessaoService;
        this.usuarioService = usuarioService;
    }

    private Usuario getUser(String email) {
        return usuarioService.findByEmail(email).orElse(null);
    }

    @GetMapping("/sessao/{sessaoId}")
    public String mostrarAssentos(@PathVariable Long sessaoId,
                                  @RequestParam(required = false) String assentos,
                                  @RequestParam(defaultValue = "false") boolean acessivel,
                                  @AuthenticationPrincipal UserDetails userDetails,
                                  Model model,
                                  RedirectAttributes ra) {
        Sessao sessao = sessaoService.findById(sessaoId).orElse(null);
        if (sessao == null) return "redirect:/filmes";
        if (!sessao.isAbertaParaReserva()) {
            ra.addFlashAttribute("error", "Esta sessão não está mais disponível para reservas.");
            return "redirect:/filmes/" + sessao.getFilme().getId();
        }
        String email = userDetails == null ? null : userDetails.getUsername();
        Set<String> ocupados = sessaoService.getAssentosOcupadosPara(sessaoId, email);
        model.addAttribute("user", email == null ? null : getUser(email));
        model.addAttribute("sessao", sessao);
        model.addAttribute("assentosDaSala", MapaAssentos.daSala(sessao.getCapacidade()));
        model.addAttribute("assentosOcupados", ocupados);
        model.addAttribute("disponiveis", sessao.getCapacidade() - ocupados.size());
        model.addAttribute("escolhidos", assentos);
        model.addAttribute("especiais", lugaresAcessiveis.daSessao(sessao));
        model.addAttribute("acessivel", acessivel);
        return "reservas/assentos";
    }

    // Quem escolhe os lugares antes de entrar passa por aqui: esta página exige login e, depois
    // dele, devolve a pessoa ao mapa com a mesma escolha
    @GetMapping("/sessao/{sessaoId}/continuar")
    public String continuar(@PathVariable Long sessaoId, @RequestParam(defaultValue = "") String assentos,
                            @RequestParam(defaultValue = "false") boolean acessivel,
                            RedirectAttributes ra) {
        ra.addAttribute("assentos", assentos);
        if (acessivel) ra.addAttribute("acessivel", true);
        return "redirect:/reservas/sessao/" + sessaoId;
    }

    /** Sessão no formato que as agendas do celular e do computador abrem. */
    @GetMapping("/{id}/calendario.ics")
    public ResponseEntity<String> calendario(@PathVariable Long id, @AuthenticationPrincipal UserDetails userDetails) {
        Reserva reserva = buscarPermitida(id, userDetails);
        if (reserva == null || !reserva.isConfirmada()) return ResponseEntity.notFound().build();
        Sessao s = reserva.getSessao();
        DateTimeFormatter formato = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
        String local = (s.getCinema() == null ? "" : s.getCinema().getNome() + ", ") + s.getSala();
        String evento = String.join("\r\n", "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//CinemaApp//PT", "BEGIN:VEVENT",
                "UID:reserva-" + reserva.getId() + "@cinemaapp",
                "DTSTAMP:" + LocalDateTime.now(ZoneOffset.UTC).format(formato) + "Z",
                "DTSTART:" + s.getDataHora().format(formato), "DTEND:" + s.getTermino().format(formato),
                "SUMMARY:" + textoIcs(s.getFilme().getTitulo()), "LOCATION:" + textoIcs(local),
                "DESCRIPTION:" + textoIcs("Poltronas " + reserva.getPoltronas()), "END:VEVENT", "END:VCALENDAR", "");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"sessao.ics\"")
                .contentType(new MediaType("text", "calendar", StandardCharsets.UTF_8)).body(evento);
    }

    private static String textoIcs(String texto) {
        return texto.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replaceAll("\\R", " ");
    }

    @PostMapping("/nova")
    public String criarReserva(
            @RequestParam Long sessaoId,
            @RequestParam String assentos,
            @RequestParam(defaultValue = "false") boolean acessivel,
            @AuthenticationPrincipal UserDetails userDetails,
            RedirectAttributes ra) {
        try {
            Reserva reserva = reservaService.criarReserva(sessaoId, assentos, userDetails.getUsername(), acessivel);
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
        Usuario usuario = getUser(userDetails.getUsername());
        Comparator<Reserva> porSessao = Comparator.comparing(r -> r.getSessao().getDataHora());
        Map<Boolean, List<Reserva>> reservas = reservaService.findReservasAtivasByEmail(userDetails.getUsername()).stream()
                .collect(Collectors.partitioningBy(Reserva::isPassada));
        model.addAttribute("user", usuario);
        model.addAttribute("reservas", reservas.get(false).stream().sorted(porSessao).toList());
        model.addAttribute("passadas", reservas.get(true).stream().sorted(porSessao.reversed()).toList());
        model.addAttribute("notas", avaliacaoService.daPessoa(usuario.getId()));
        return "reservas/list";
    }

    @PostMapping("/{id}/nota")
    public String avaliar(@PathVariable Long id, @RequestParam int nota,
                          @AuthenticationPrincipal UserDetails userDetails, RedirectAttributes ra) {
        try {
            avaliacaoService.avaliar(id, userDetails.getUsername(), nota);
            ra.addFlashAttribute("success", nota == 0 ? "Nota retirada." : "Nota registrada. Obrigado!");
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        } catch (DataIntegrityViolationException e) {
            // dois toques seguidos: o primeiro já gravou a nota
            ra.addFlashAttribute("success", "Nota registrada. Obrigado!");
        }
        return "redirect:/reservas/minhas";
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
