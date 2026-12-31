package com.cinemaapp.controllers;

import com.cinemaapp.service.CinemaManagerService;
import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Reserva;
import com.cinemaapp.service.FilmeService;
import com.cinemaapp.service.PainelService;
import com.cinemaapp.service.SessaoService;
import com.cinemaapp.service.ReservaService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final FilmeService filmeService;
    private final ReservaService reservaService;
    private final UsuarioService usuarioService;
    private final CinemaManagerService cinemaManagerService;
    private final SessaoService sessaoService;
    private final PainelService painelService;

    public AdminController(FilmeService filmeService, ReservaService reservaService,
                            UsuarioService usuarioService, CinemaManagerService cinemaManagerService,
                           SessaoService sessaoService, PainelService painelService) {
        this.sessaoService = sessaoService;
        this.painelService = painelService;
        this.filmeService = filmeService;
        this.reservaService = reservaService;
        this.usuarioService = usuarioService;
        this.cinemaManagerService = cinemaManagerService;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        model.addAttribute("user", usuarioService.findByEmail(auth.getName()).orElse(null));
        model.addAttribute("totalFilmes", filmeService.findAll().stream().filter(Filme::isEmCartaz).count());
        model.addAttribute("poltronasVendidas", painelService.poltronasVendidas());
        model.addAttribute("proximasSessoes", painelService.proximasSessoes(6));
        model.addAttribute("receitaPorFilme", painelService.receitaPorFilme(6));
        model.addAttribute("reservasPorDia", painelService.reservasPorDia());
        model.addAttribute("receita", reservaService.sumReceita());
        model.addAttribute("totalUsuarios", usuarioService.count());
        model.addAttribute("reservasRecentes", reservaService.findRecentes());
        return "admin/dashboard";
    }

    @GetMapping("/filmes")
    public String filmes(Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        model.addAttribute("user", usuarioService.findByEmail(auth.getName()).orElse(null));
        model.addAttribute("filmes", filmeService.findAll());
        model.addAttribute("sessoes", sessaoService.futurasPorFilme());
        return "admin/filmes";
    }

    @GetMapping("/reservas")
    public String todasReservas(@RequestParam(defaultValue = "") String busca, @RequestParam(defaultValue = "") String situacao,
                                @RequestParam(defaultValue = "1") int pagina, Model model) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        model.addAttribute("user", usuarioService.findByEmail(auth.getName()).orElse(null));
        Page<Reserva> reservas = reservaService.buscar(busca, situacao, pagina);
        model.addAttribute("reservas", reservas.getContent());
        model.addAttribute("paginas", reservas);
        model.addAttribute("busca", busca);
        model.addAttribute("situacao", situacao);
        model.addAttribute("titulo", "Todas as Reservas");
        model.addAttribute("mostrarUsuario", true);
        return "reservas/list";
    }

    @PostMapping("/gestor/executar")
    public String executarGestor(RedirectAttributes ra) {
        CinemaManagerService.Resultado resultado = cinemaManagerService.executar();
        ra.addFlashAttribute("success",
                resultado.filmesImportados() + " filme(s) importado(s), "
                        + resultado.filmesRemovidos() + " tirado(s) de cartaz, "
                        + resultado.sessoesCriadas() + " sessão(ões) criada(s), "
                        + resultado.lancamentos() + " estreia(s) em breve.");
        return "redirect:/admin/dashboard";
    }
}
