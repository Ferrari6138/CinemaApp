package com.cinemaapp.controllers;

import com.cinemaapp.service.EncontroService;
import com.cinemaapp.service.EncontroService.EncontroException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * "Ir junto": o código do convite e a chave de cada pessoa são a única credencial. A conta e o cookie não
 * participam, e por isso estes endereços dispensam o token CSRF em SecurityConfig.
 */
@RestController
@RequestMapping(path = "/juntos", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
public class EncontroController {

    public record Pedido(Long sessaoId, String nome, String chave, List<String> poltronas, boolean comprando, boolean comecar) {}

    private final EncontroService encontros;

    public EncontroController(EncontroService encontros) { this.encontros = encontros; }

    private static <T> ResponseEntity<T> ok(T corpo) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(corpo); }

    @PostMapping
    public ResponseEntity<EncontroService.Entrada> criar(@RequestBody Pedido p, HttpServletRequest pedido) {
        return ok(encontros.criar(p.sessaoId() == null ? -1 : p.sessaoId(), p.nome(), pedido.getRemoteAddr()));
    }

    @PostMapping("/{codigo}/entrar")
    public ResponseEntity<EncontroService.Entrada> entrar(@PathVariable String codigo, @RequestBody Pedido p, HttpServletRequest pedido) {
        return ok(encontros.entrar(codigo, p.nome(), pedido.getRemoteAddr()));
    }

    @PostMapping("/{codigo}")
    public ResponseEntity<EncontroService.Estado> atualizar(@PathVariable String codigo, @RequestBody Pedido p) {
        return ok(encontros.atualizar(codigo, p.chave(), p.poltronas(), p.comprando(), p.comecar()));
    }

    @PostMapping("/{codigo}/sair")
    public ResponseEntity<Map<String, Boolean>> sair(@PathVariable String codigo, @RequestBody Pedido p) {
        encontros.sair(codigo, p.chave());
        return ok(Map.of("saiu", true));
    }

    @ExceptionHandler(EncontroException.class)
    public ResponseEntity<Map<String, String>> recusar(EncontroException e) {
        return ResponseEntity.status(e.status).cacheControl(CacheControl.noStore()).body(Map.of("erro", e.getMessage()));
    }
}
