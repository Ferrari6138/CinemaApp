package com.cinemaapp.controllers;

import com.cinemaapp.models.Cinema;
import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Genero;
import com.cinemaapp.models.Sessao;
import com.cinemaapp.models.Usuario;
import com.cinemaapp.repository.CinemaRepository;
import com.cinemaapp.repository.GeneroRepository;
import com.cinemaapp.service.ExclusaoBloqueadaException;
import com.cinemaapp.service.AvaliacaoService;
import com.cinemaapp.service.FilmeService;
import com.cinemaapp.service.ImagemService;
import com.cinemaapp.service.LancamentoService;
import com.cinemaapp.service.SessaoService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.format.annotation.DateTimeFormat;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import com.cinemaapp.service.UsuarioService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/filmes")
public class FilmeController {

    /** A fila na calçada mostra quem tem ingresso para as sessões das próximas horas. */
    private static final int HORAS_DA_FILA = 3;

    private final FilmeService filmeService;
    private final UsuarioService usuarioService;
    private final GeneroRepository generoRepository;
    private final CinemaRepository cinemaRepository;

    private final SessaoService sessaoService;
    private final ImagemService imagemService;
    private final ObjectMapper objectMapper;
    private final LancamentoService lancamentoService;
    private final AvaliacaoService avaliacaoService;

    public FilmeController(FilmeService filmeService, UsuarioService usuarioService,
                            GeneroRepository generoRepository, CinemaRepository cinemaRepository,
                           SessaoService sessaoService, ImagemService imagemService, ObjectMapper objectMapper,
                           LancamentoService lancamentoService, AvaliacaoService avaliacaoService) {
        this.avaliacaoService = avaliacaoService;
        this.lancamentoService = lancamentoService;
        this.sessaoService = sessaoService;
        this.imagemService = imagemService;
        this.objectMapper = objectMapper;
        this.filmeService = filmeService;
        this.usuarioService = usuarioService;
        this.generoRepository = generoRepository;
        this.cinemaRepository = cinemaRepository;
    }

    private Usuario getAuthenticatedUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return usuarioService.findByEmail(auth.getName()).orElse(null);
    }

    // "preco", "emCartaz", "id", "generos" e "sessoes" são tratados manualmente nos métodos
    // abaixo; sem isso o binding automático tenta converter "preco" (ex: "32,00") direto
    // para BigDecimal e quebra, e um checkbox desmarcado de "emCartaz" não seria distinguível
    // do valor default.
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.setDisallowedFields("preco", "emCartaz", "id", "generos", "sessoes");
    }

    private boolean isAdmin(Usuario usuario) {
        return usuario != null && "ADMIN".equals(usuario.getRole());
    }

    /** Um filme da programação com os próximos horários dele. */
    public record ItemDaProgramacao(Filme filme, List<Sessao> sessoes) {}

    @GetMapping
    public String programacao(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long generoId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia,
            Model model) throws JsonProcessingException {
        List<Filme> emCartaz = filmeService.findAll().stream().filter(Filme::isEmCartaz).toList();
        Map<Long, List<Sessao>> sessoes = sessaoService.futurasPorFilme();

        String busca = q == null ? "" : semAcento(q.trim());
        List<ItemDaProgramacao> programacao = emCartaz.stream()
                .filter(f -> semAcento(f.getTitulo()).contains(busca))
                .filter(f -> generoId == null || f.getGeneros().stream().anyMatch(g -> g.getId().equals(generoId)))
                .map(f -> new ItemDaProgramacao(f, sessoes.getOrDefault(f.getId(), List.of()).stream()
                        .filter(s -> dia == null || s.getDataHora().toLocalDate().equals(dia)).toList()))
                .filter(item -> dia == null || !item.sessoes().isEmpty())
                .toList();

        model.addAttribute("user", getAuthenticatedUser());
        model.addAttribute("programacao", programacao);
        model.addAttribute("fachada", dadosDaFachada(emCartaz, sessoes));
        LocalTime agora = LocalTime.now();
        model.addAttribute("hora", agora.getHour() + agora.getMinute() / 60.0);
        model.addAttribute("chegando", sessaoService.pessoasChegando(HORAS_DA_FILA));
        model.addAttribute("dias", emCartaz.stream().flatMap(f -> sessoes.getOrDefault(f.getId(), List.of()).stream())
                .map(s -> s.getDataHora().toLocalDate()).distinct().sorted().limit(7).toList());
        model.addAttribute("lancamentos", lancamentoService.proximos().stream().limit(6).toList());
        model.addAttribute("generos", generoRepository.emOrdem());
        model.addAttribute("medias", avaliacaoService.medias());
        model.addAttribute("q", q);
        model.addAttribute("generoId", generoId);
        model.addAttribute("dia", dia);
        return "filmes/list";
    }

    @GetMapping("/em-breve")
    public String emBreve(Model model) {
        model.addAttribute("user", getAuthenticatedUser());
        model.addAttribute("lancamentos", lancamentoService.proximos());
        return "filmes/em-breve";
    }

    // Lido pela cena 3D em cinema.js; o Thymeleaf escapa o texto ao pôr no atributo
    private String dadosDaFachada(List<Filme> filmes, Map<Long, List<Sessao>> sessoes) throws JsonProcessingException {
        List<Map<String, Object>> dados = new ArrayList<>();
        for (Filme f : filmes.stream().limit(8).toList()) {
            List<Sessao> proximas = sessoes.getOrDefault(f.getId(), List.of());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", f.getId());
            item.put("titulo", f.getTitulo());
            item.put("imagem", f.getCapaUrl());
            item.put("href", "/filmes/" + f.getId());
            item.put("horario", proximas.isEmpty() ? "em breve"
                    : proximas.get(0).getDiaCurto() + "  " + proximas.get(0).getHora() + "  " + proximas.get(0).getSala());
            dados.add(item);
        }
        return objectMapper.writeValueAsString(dados);
    }

    private static String semAcento(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/novo")
    public String mostrarFormularioNovoFilme(Model model) {
        model.addAttribute("user", getAuthenticatedUser());
        model.addAttribute("filme", new Filme());
        model.addAttribute("generos", generoRepository.emOrdem());
        return "filmes/form";
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/novo")
    public String salvarFilme(
            @ModelAttribute Filme filme,
            @RequestParam("file") MultipartFile file,
            @RequestParam("preco") String precoStr,
            @RequestParam(value = "emCartaz", required = false) Boolean emCartaz,
            @RequestParam(value = "generoIds", required = false) List<Long> generoIds,
            RedirectAttributes ra) {

        BigDecimal preco = lerPreco(precoStr);
        if (preco == null) {
            ra.addFlashAttribute("error", "Preço inválido. Escreva só o valor, como 32,00.");
            return "redirect:/filmes/novo";
        }
        filme.setPreco(preco);
        filme.setEmCartaz(Boolean.TRUE.equals(emCartaz));

        if (!file.isEmpty()) {
            try {
                filme.setImagem(imagemService.salvar(file));
            } catch (IllegalArgumentException e) {
                ra.addFlashAttribute("error", e.getMessage());
                return "redirect:/filmes/novo";
            }
        }

        if (generoIds != null) {
            filme.setGeneros(generoRepository.findAllById(generoIds));
        }

        filmeService.save(filme);
        ra.addFlashAttribute("success", "Filme cadastrado com sucesso!");
        return "redirect:/filmes/" + filme.getId();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/editar/{id}")
    public String mostrarFormularioEdicao(@PathVariable Long id, Model model) {
        model.addAttribute("user", getAuthenticatedUser());
        Filme filme = filmeService.findById(id).orElse(null);
        if (filme == null) return "redirect:/filmes";
        model.addAttribute("filme", filme);
        model.addAttribute("generos", generoRepository.emOrdem());
        return "filmes/form";
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/editar/{id}")
    public String atualizarFilme(
            @PathVariable Long id,
            @ModelAttribute Filme filmeAtualizado,
            @RequestParam("file") MultipartFile file,
            @RequestParam("preco") String precoStr,
            @RequestParam(value = "emCartaz", required = false) Boolean emCartaz,
            @RequestParam(value = "generoIds", required = false) List<Long> generoIds,
            RedirectAttributes ra) {

        Filme existente = filmeService.findById(id).orElse(null);
        if (existente == null) return "redirect:/filmes";

        existente.setTitulo(filmeAtualizado.getTitulo());
        existente.setDescricao(filmeAtualizado.getDescricao());
        existente.setAno(filmeAtualizado.getAno());
        existente.setDuracao(filmeAtualizado.getDuracao());
        existente.setClassificacao(filmeAtualizado.getClassificacao());
        BigDecimal preco = lerPreco(precoStr);
        if (preco == null) {
            ra.addFlashAttribute("error", "Preço inválido. Escreva só o valor, como 32,00.");
            return "redirect:/filmes/editar/" + id;
        }
        existente.setPreco(preco);
        existente.setEmCartaz(Boolean.TRUE.equals(emCartaz));

        if (!file.isEmpty()) {
            try {
                existente.setImagem(imagemService.salvar(file));
            } catch (IllegalArgumentException e) {
                ra.addFlashAttribute("error", e.getMessage());
                return "redirect:/filmes/editar/" + id;
            }
        }

        if (generoIds != null) {
            existente.setGeneros(generoRepository.findAllById(generoIds));
        } else {
            existente.setGeneros(List.of());
        }

        filmeService.save(existente);
        ra.addFlashAttribute("success", "Filme atualizado com sucesso!");
        return "redirect:/filmes/" + id;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/deletar")
    public String deletarFilme(@PathVariable Long id, RedirectAttributes ra) {
        try {
            filmeService.deleteById(id);
        } catch (ExclusaoBloqueadaException e) {
            ra.addFlashAttribute("error", e.getMessage());
            return "redirect:/filmes/" + id;
        }
        ra.addFlashAttribute("success", "Filme removido.");
        return "redirect:/filmes";
    }

    @GetMapping("/{id}")
    public String detalhesFilme(@PathVariable Long id, Model model) {
        Filme filme = filmeService.findById(id).orElse(null);
        Usuario usuario = getAuthenticatedUser();
        if (filme == null || (!filme.isEmCartaz() && !isAdmin(usuario))) return "redirect:/filmes";
        model.addAttribute("user", usuario);
        model.addAttribute("filme", filme);
        model.addAttribute("media", avaliacaoService.medias().get(id));
        model.addAttribute("sessoesPorCinema", agruparSessoesPorCinema(filme));
        return "filmes/detalhes";
    }

    private Map<Cinema, List<Sessao>> agruparSessoesPorCinema(Filme filme) {
        LocalDateTime agora = LocalDateTime.now();
        Map<Cinema, List<Sessao>> porCinema = new LinkedHashMap<>();
        for (Cinema cinema : cinemaRepository.findAll()) {
            List<Sessao> sessoes = filme.getSessoes().stream()
                    .filter(s -> Boolean.TRUE.equals(s.getAtiva())
                            && s.getDataHora().isAfter(agora)
                            && s.getCinema() != null
                            && s.getCinema().getId().equals(cinema.getId()))
                    .toList();
            porCinema.put(cinema, sessoes);
        }
        return porCinema;
    }

    /** Null quando o texto não é um preço: gravar zero deixaria o filme de graça por um erro de digitação. */
    private static BigDecimal lerPreco(String texto) {
        String limpo = texto.trim().replace(',', '.');
        return limpo.matches("\\d{1,6}(\\.\\d{1,2})?") ? new BigDecimal(limpo) : null;
    }
}
