package com.cinemaapp.security;

import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;

/** Encerra os logins abertos de uma conta quando as permissões ou a senha mudam. */
@Component
public class LoginsAtivos {

    private final FindByIndexNameSessionRepository<? extends Session> logins;

    public LoginsAtivos(FindByIndexNameSessionRepository<? extends Session> logins) {
        this.logins = logins;
    }

    public void encerrar(String email) {
        encerrarOutros(email, null);
    }

    /** Encerra todos, menos o login de quem fez o pedido. */
    public void encerrarOutros(String email, String manter) {
        logins.findByPrincipalName(email).keySet().stream()
                .filter(id -> !id.equals(manter)).toList().forEach(logins::deleteById);
    }
}
