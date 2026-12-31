package com.cinemaapp.controllers;

import com.cinemaapp.models.Audio;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.repository.CinemaRepository;
import com.cinemaapp.service.ExclusaoBloqueadaException;
import com.cinemaapp.service.FilmeService;
import com.cinemaapp.service.SessaoService;
import com.cinemaapp.service.UsuarioService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Controller
@RequestMapping("/sessoes")
public class SessaoController {

    private static final DateTimeFormatter HORARIO = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private final SessaoService sessaoService;
    private final FilmeService filmeService;
    private final UsuarioService usuarioService;
    private final CinemaRepository cinemaRepository;

    public SessaoController(SessaoService sessaoService, FilmeService filmeService,
                             UsuarioService usuarioService, CinemaRepository cinemaRepository) {
        this.sessaoService = sessaoService;
        this.filmeService = filmeService;
        this.usuarioService = usuarioService;
        this.cinemaRepository = cinemaRepository;
    }

    private com.cinemaapp.models.Usuario getUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return usuarioService.findByEmail(auth.getName()).orElse(null);
    }

    @ModelAttribute("salas")
    public List<String> salas() { return Sessao.SALAS; }

    @ModelAttribute("audios")
    public Audio[] audios() { return Audio.values(); }

    // Se a sala já estiver ocupada, prepara o formulário com o aviso e o que foi digitado
    private boolean salaOcupada(Sessao sessao, Model model) {
        Sessao outra = sessaoService.buscarConflito(sessao).orElse(null);
        if (outra == null) return false;
        voltarAoFormulario(sessao, model, sessao.getSala() + " já está ocupada: \"" + outra.getFilme().getTitulo()
                + "\" vai de " + HORARIO.format(outra.getDataHora()) + " a " + HORARIO.format(outra.getTermino())
                + ". Escolha outro horário ou outra sala.");
        return true;
    }

    // O navegador já confere, mas o envio pode vir de fora dele
    private boolean foraDoPermitido(Sessao sessao, Model model) {
        if (sessao.getCapacidade() >= 10 && sessao.getCapacidade() <= 100 && Sessao.SALAS.contains(sessao.getSala())) return false;
        voltarAoFormulario(sessao, model, "Escolha uma sala da lista e de 10 a 100 poltronas.");
        return true;
    }

    private void voltarAoFormulario(Sessao sessao, Model model, String erro) {
        model.addAttribute("error", erro);
        model.addAttribute("user", getUser());
        model.addAttribute("filme", sessao.getFilme());
        model.addAttribute("sessao", sessao);
        model.addAttribute("cinemas", cinemaRepository.findAll());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/nova/{filmeId}")
    public String formNova(@PathVariable Long filmeId, Model model) {
        model.addAttribute("user", getUser());
        model.addAttribute("filme", filmeService.findById(filmeId).orElseThrow());
        model.addAttribute("sessao", new Sessao());
        model.addAttribute("cinemas", cinemaRepository.findAll());
        return "sessoes/form";
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/nova/{filmeId}")
    public String salvar(
            @PathVariable Long filmeId,
            @RequestParam Long cinemaId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime dataHora,
            @RequestParam String sala,
            @RequestParam Integer capacidade,
            @RequestParam(required = false) Audio audio,
            Model model,
            RedirectAttributes ra) {

        Sessao sessao = new Sessao();
        sessao.setFilme(filmeService.findById(filmeId).orElseThrow());
        sessao.setCinema(cinemaRepository.findById(cinemaId).orElseThrow());
        sessao.setDataHora(dataHora);
        sessao.setSala(sala);
        sessao.setCapacidade(capacidade);
        sessao.setAudio(audio);
        sessao.setAtiva(true);
        if (foraDoPermitido(sessao, model) || salaOcupada(sessao, model)) return "sessoes/form";
        sessaoService.save(sessao);

        ra.addFlashAttribute("success", "Sessão criada com sucesso!");
        return "redirect:/filmes/" + filmeId;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/editar/{id}")
    public String formEditar(@PathVariable Long id, Model model) {
        Sessao sessao = sessaoService.findById(id).orElse(null);
        if (sessao == null) return "redirect:/filmes";
        model.addAttribute("user", getUser());
        model.addAttribute("filme", sessao.getFilme());
        model.addAttribute("sessao", sessao);
        model.addAttribute("cinemas", cinemaRepository.findAll());
        return "sessoes/form";
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/editar/{id}")
    public String atualizar(
            @PathVariable Long id,
            @RequestParam Long cinemaId,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm") LocalDateTime dataHora,
            @RequestParam String sala,
            @RequestParam Integer capacidade,
            @RequestParam(required = false) Audio audio,
            Model model,
            RedirectAttributes ra) {

        Sessao sessao = sessaoService.findById(id).orElseThrow();
        sessao.setCinema(cinemaRepository.findById(cinemaId).orElseThrow());
        sessao.setDataHora(dataHora);
        sessao.setSala(sala);
        sessao.setCapacidade(capacidade);
        sessao.setAudio(audio);
        if (foraDoPermitido(sessao, model) || salaOcupada(sessao, model)) return "sessoes/form";
        try {
            long reservas = sessaoService.atualizar(sessao);
            ra.addFlashAttribute("success", "Sessão atualizada com sucesso!" + (reservas == 0 ? ""
                    : " Há " + reservas + " reserva(s) nela: os ingressos já mostram a mudança, mas o site não avisa quem comprou."));
        } catch (IllegalArgumentException e) {
            voltarAoFormulario(sessao, model, e.getMessage());
            return "sessoes/form";
        }
        return "redirect:/filmes/" + sessao.getFilme().getId();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/vendas")
    public String mudarVendas(@PathVariable Long id, @RequestParam boolean abertas, RedirectAttributes ra) {
        Long filmeId = sessaoService.findById(id).orElseThrow().getFilme().getId();
        try {
            long reservas = sessaoService.mudarVendas(id, abertas);
            ra.addFlashAttribute("success", abertas ? "Vendas reabertas." : "Vendas pausadas." + (reservas == 0 ? ""
                    : " Quem já reservou (" + reservas + ") continua com o lugar garantido."));
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/filmes/" + filmeId;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/deletar")
    public String deletar(@PathVariable Long id, RedirectAttributes ra) {
        Sessao sessao = sessaoService.findById(id).orElseThrow();
        Long filmeId = sessao.getFilme().getId();
        try {
            sessaoService.deleteById(id);
            ra.addFlashAttribute("success", "Sessão removida.");
        } catch (ExclusaoBloqueadaException e) {
            ra.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/filmes/" + filmeId;
    }
}
