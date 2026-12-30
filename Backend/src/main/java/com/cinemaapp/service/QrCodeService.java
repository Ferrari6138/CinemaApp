package com.cinemaapp.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class QrCodeService {

    /** QR Code em SVG, pronto para ser colocado na página. O texto não aparece no SVG. */
    public String gerarSvg(String texto) {
        BitMatrix m;
        try {
            m = new QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, 0, 0, Map.of(EncodeHintType.MARGIN, 4));
        } catch (WriterException e) {
            throw new IllegalArgumentException("Texto inválido para QR Code", e);
        }
        StringBuilder pontos = new StringBuilder();
        for (int y = 0; y < m.getHeight(); y++) {
            for (int x = 0; x < m.getWidth(); x++) {
                if (m.get(x, y)) pontos.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + m.getWidth() + " " + m.getHeight()
                + "\" shape-rendering=\"crispEdges\" role=\"img\" aria-label=\"QR Code\">"
                + "<path fill=\"#fff\" d=\"M0 0h" + m.getWidth() + "v" + m.getHeight() + "H0z\"/>"
                + "<path d=\"" + pontos + "\"/></svg>";
    }
}
