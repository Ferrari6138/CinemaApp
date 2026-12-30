package com.cinemaapp.service;

import com.cinemaapp.models.Reserva;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * Pix em modo de teste: nenhum banco é chamado e nenhum valor é cobrado. O código não segue
 * o padrão do Banco Central de propósito, para que nenhum aplicativo consiga pagá-lo.
 * Para cobrar de verdade, troque esta classe pela integração com um provedor e chame
 * ReservaService.confirmarPagamento apenas quando ele avisar que o pagamento caiu.
 */
@Service
public class PixTesteService {

    public String gerarCodigo(Reserva reserva) {
        return String.format(Locale.ROOT, "CINEMAAPP-PIX-DE-TESTE-NAO-PAGAR-RESERVA-%d-VALOR-%.2f",
                reserva.getId(), reserva.getValorTotal());
    }
}
