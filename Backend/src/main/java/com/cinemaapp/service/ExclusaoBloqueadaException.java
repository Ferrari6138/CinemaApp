package com.cinemaapp.service;

/** A exclusão apagaria reservas confirmadas. A mensagem é exibida ao administrador. */
public class ExclusaoBloqueadaException extends RuntimeException {

    public ExclusaoBloqueadaException(String mensagem) {
        super(mensagem);
    }
}
