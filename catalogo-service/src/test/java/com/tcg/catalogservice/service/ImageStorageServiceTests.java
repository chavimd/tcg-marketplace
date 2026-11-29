package com.tcg.catalogservice.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImageStorageServiceTests {

    private final ImageStorageService service = new ImageStorageService();

    @Test
    void rechazaArchivosVacios() {
        var archivo = new MockMultipartFile("file", "vacio.png", "image/png", new byte[0]);

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.validar(archivo));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void rechazaArchivosQueNoSonImagen() {
        var archivo = new MockMultipartFile("file", "notas.txt", "text/plain", "hola".getBytes());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.validar(archivo));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void rechazaImagenesDeMasDeCincoMegas() {
        byte[] grande = new byte[5 * 1024 * 1024 + 1];
        var archivo = new MockMultipartFile("file", "grande.png", "image/png", grande);

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.validar(archivo));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    @Test
    void reduceUnaImagenGrandeAMilDoscientosPx() throws Exception {
        byte[] original = imagenPng(2000, 1000);

        byte[] optimizada = service.optimizar(original);

        BufferedImage resultado = ImageIO.read(new ByteArrayInputStream(optimizada));
        assertEquals(1200, resultado.getWidth());
        assertEquals(600, resultado.getHeight());
    }

    @Test
    void noAmpliaImagenesPequenas() throws Exception {
        byte[] original = imagenPng(320, 240);

        byte[] optimizada = service.optimizar(original);

        BufferedImage resultado = ImageIO.read(new ByteArrayInputStream(optimizada));
        assertEquals(320, resultado.getWidth());
        assertEquals(240, resultado.getHeight());
    }

    @Test
    void rechazaBytesQueNoSonUnaImagen() {
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.optimizar("no soy una imagen".getBytes()));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }

    private static byte[] imagenPng(int ancho, int alto) throws Exception {
        BufferedImage imagen = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        var g = imagen.createGraphics();
        g.setColor(java.awt.Color.ORANGE);
        g.fillRect(0, 0, ancho, alto);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(imagen, "png", out);
        return out.toByteArray();
    }
}
