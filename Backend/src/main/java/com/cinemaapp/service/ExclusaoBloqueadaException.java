package com.cinemaapp.service;

/** A exclusão apagaria reservas ativas. A mensagem é exibida ao administrador. */
public class ExclusaoBloqueadaException extends RuntimeException {

    public ExclusaoBloqueadaException(String mensagem) {
        super(mensagem);
    }
}
