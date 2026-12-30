package com.cinemaapp.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.UUID;

/**
 * Guarda as imagens enviadas. O arquivo original nunca vai para o disco: a imagem é aberta e
 * gravada de novo como JPEG, com nome sorteado. Assim um HTML ou SVG disfarçado de foto não
 * chega ao navegador de ninguém, e dados embutidos na foto, como a localização, ficam para trás.
 */
@Service
public class ImagemService {

    private static final Logger log = LoggerFactory.getLogger(ImagemService.class);
    private static final long PIXELS_MAXIMOS = 40_000_000;
    private static final int LADO_MAXIMO = 1200;

    private final Path pasta;

    public ImagemService(@Value("${app.upload.dir}") String pasta) {
        this.pasta = Path.of(pasta).toAbsolutePath().normalize();
    }

    public String salvar(MultipartFile arquivo) {
        BufferedImage imagem = endireitar(ler(arquivo), orientacao(arquivo));
        double escala = Math.min(1, (double) LADO_MAXIMO / Math.max(imagem.getWidth(), imagem.getHeight()));
        int largura = Math.max(1, (int) Math.round(imagem.getWidth() * escala));
        int altura = Math.max(1, (int) Math.round(imagem.getHeight() * escala));
        BufferedImage pronta = new BufferedImage(largura, altura, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = pronta.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(imagem, 0, 0, largura, altura, Color.WHITE, null);
        g.dispose();
        String nome = UUID.randomUUID() + ".jpg";
        try {
            Files.createDirectories(pasta);
            ImageIO.write(pronta, "jpg", pasta.resolve(nome).toFile());
        } catch (IOException e) {
            log.error("Falha ao gravar imagem", e);
            throw new IllegalArgumentException("Não foi possível guardar a imagem agora. Tente novamente.");
        }
        return nome;
    }

    private BufferedImage ler(MultipartFile arquivo) {
        try (InputStream entrada = arquivo.getInputStream();
             ImageInputStream dados = ImageIO.createImageInputStream(entrada)) {
            Iterator<ImageReader> leitores = ImageIO.getImageReaders(dados);
            if (leitores.hasNext()) {
                ImageReader leitor = leitores.next();
                try {
                    leitor.setInput(dados, true, true);
                    // confere o tamanho antes de abrir: um arquivo pequeno pode virar gigabytes na memória
                    if ((long) leitor.getWidth(0) * leitor.getHeight(0) > PIXELS_MAXIMOS) {
                        throw new IllegalArgumentException("A imagem é grande demais. Use uma com até 40 megapixels.");
                    }
                    return leitor.read(0);
                } finally {
                    leitor.dispose();
                }
            }
        } catch (IOException e) {
            log.debug("Imagem ilegível", e);
        }
        throw new IllegalArgumentException("Não consegui abrir essa imagem. Envie um arquivo JPG ou PNG.");
    }

    /** Celulares gravam a foto deitada e anotam o giro no EXIF, que se perde ao regravar. Aplica o giro antes. */
    private static BufferedImage endireitar(BufferedImage imagem, int orientacao) {
        int quartos = switch (orientacao) { case 6 -> 1; case 3 -> 2; case 8 -> 3; default -> 0; };
        if (quartos == 0) return imagem;
        int l = imagem.getWidth(), a = imagem.getHeight();
        BufferedImage girada = new BufferedImage(quartos == 2 ? l : a, quartos == 2 ? a : l, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = girada.createGraphics();
        g.translate(girada.getWidth() / 2.0, girada.getHeight() / 2.0);
        g.rotate(quartos * Math.PI / 2);
        g.translate(-l / 2.0, -a / 2.0);
        g.drawImage(imagem, 0, 0, Color.WHITE, null);
        g.dispose();
        return girada;
    }

    /** Lê só a marca de orientação do bloco EXIF de um JPEG; 1 (normal) quando não houver. */
    static int orientacao(MultipartFile arquivo) {
        try (InputStream entrada = arquivo.getInputStream()) {
            ByteBuffer b = ByteBuffer.wrap(entrada.readNBytes(128 * 1024));
            if (b.getShort(0) != (short) 0xFFD8) return 1;
            int p = 2;
            while ((b.getShort(p) & 0xFFFF) != 0xFFE1) {
                if ((b.getShort(p) & 0xFF00) != 0xFF00 || b.getShort(p) == (short) 0xFFDA) return 1;
                p += 2 + (b.getShort(p + 2) & 0xFFFF);
            }
            int tiff = p + 10;
            if (b.getInt(p + 4) != 0x45786966) return 1; // "Exif"
            b.order(b.getShort(tiff) == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
            int lista = tiff + b.getInt(tiff + 4);
            int itens = b.getShort(lista) & 0xFFFF;
            for (int i = 0; i < itens; i++) {
                int item = lista + 2 + i * 12;
                if (b.getShort(item) == 0x0112) return b.getShort(item + 8);
            }
        } catch (IOException | IndexOutOfBoundsException e) {
            return 1; // bloco ausente ou estragado: a foto fica como veio
        }
        return 1;
    }

    public void apagar(String nome) {
        if (nome == null || nome.isBlank()) return;
        Path arquivo = pasta.resolve(nome).normalize();
        if (!arquivo.startsWith(pasta)) return;
        try {
            Files.deleteIfExists(arquivo);
        } catch (IOException e) {
            log.warn("Não foi possível apagar a imagem {}", nome, e);
        }
    }
}
