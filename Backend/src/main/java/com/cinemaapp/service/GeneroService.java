package com.cinemaapp.service;

import com.cinemaapp.models.Filme;
import com.cinemaapp.models.Genero;
import com.cinemaapp.repository.FilmeRepository;
import com.cinemaapp.repository.GeneroRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class GeneroService {

    private static final int TAMANHO = 40;

    private final GeneroRepository generoRepository;
    private final FilmeRepository filmeRepository;

    public GeneroService(GeneroRepository generoRepository, FilmeRepository filmeRepository) {
        this.generoRepository = generoRepository;
        this.filmeRepository = filmeRepository;
    }

    /** Gêneros em ordem alfabética, com o total de filmes de cada um. */
    @Transactional(readOnly = true)
    public Map<Genero, Long> comTotais() {
        Map<Long, Long> totais = generoRepository.contarFilmes().stream()
                .collect(Collectors.toMap(l -> (Long) l[0], l -> (Long) l[1]));
        Map<Genero, Long> resultado = new LinkedHashMap<>();
        generoRepository.emOrdem().forEach(g -> resultado.put(g, totais.getOrDefault(g.getId(), 0L)));
        return resultado;
    }

    @Transactional
    public void criar(String nome) {
        generoRepository.save(new Genero(validar(nome, null)));
    }

    @Transactional
    public void renomear(Long id, String nome) {
        String novo = validar(nome, id);
        buscar(id).setNome(novo);
    }

    @Transactional
    public void excluir(Long id) {
        Genero genero = buscar(id);
        int filmes = filmeRepository.findByGeneroId(id).size();
        if (filmes > 0) {
            throw new IllegalArgumentException("\"" + genero.getNome() + "\" está em " + filmes
                    + " filme(s). Junte-o a outro gênero ou tire-o dos filmes antes de excluir.");
        }
        generoRepository.delete(genero);
    }

    /** Passa os filmes de um gênero para outro e exclui o primeiro. */
    @Transactional
    public int juntar(Long de, Long para) {
        if (de.equals(para)) throw new IllegalArgumentException("Escolha dois gêneros diferentes.");
        Genero sai = buscar(de), fica = buscar(para);
        List<Filme> filmes = filmeRepository.findByGeneroId(de);
        for (Filme filme : filmes) {
            filme.getGeneros().remove(sai);
            if (!filme.getGeneros().contains(fica)) filme.getGeneros().add(fica);
        }
        generoRepository.delete(sai);
        return filmes.size();
    }

    private Genero buscar(Long id) {
        return generoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Gênero não encontrado."));
    }

    private String validar(String nome, Long id) {
        String limpo = nome.strip().replaceAll("\\s+", " ");
        if (limpo.isEmpty() || limpo.length() > TAMANHO) {
            throw new IllegalArgumentException("O nome do gênero precisa ter de 1 a " + TAMANHO + " letras.");
        }
        generoRepository.findByNomeIgnoreCase(limpo).filter(g -> !g.getId().equals(id)).ifPresent(g -> {
            throw new IllegalArgumentException("Já existe o gênero \"" + g.getNome() + "\". Para unir os dois, use \"Juntar gêneros\".");
        });
        return limpo;
    }
}
