package com.tcg.catalogservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.PutBucketPolicyRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

@Service
public class ImageStorageService {

    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_DIMENSION = 1200;
    private static final float JPEG_QUALITY = 0.85f;

    @Value("${app.storage.r2.endpoint:}")
    private String endpoint;

    @Value("${app.storage.r2.account-id:}")
    private String accountId;

    @Value("${app.storage.r2.bucket:}")
    private String bucket;

    @Value("${app.storage.r2.access-key:}")
    private String accessKey;

    @Value("${app.storage.r2.secret-key:}")
    private String secretKey;

    @Value("${app.storage.r2.public-base-url:}")
    private String publicBaseUrl;

    @Value("${app.storage.r2.region:auto}")
    private String region;

    @Value("${app.storage.r2.public-read:false}")
    private boolean publicRead;

    private volatile boolean bucketReady;

    public boolean isEnabled() {
        boolean hasEndpoint = !endpoint.isBlank() || !accountId.isBlank();
        return hasEndpoint && !bucket.isBlank()
                && !accessKey.isBlank() && !secretKey.isBlank();
    }

    public String upload(MultipartFile file, String folder) throws IOException {
        if (!isEnabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El almacenamiento de imágenes no está configurado");
        }
        validar(file);

        String key = carpeta(folder) + "/" + UUID.randomUUID() + ".jpg";
        byte[] optimizada = optimizar(file.getBytes());

        S3Client client = client();
        try {
            asegurarBucket(client);
            client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .contentType("image/jpeg")
                            .cacheControl("public, max-age=31536000, immutable")
                            .build(),
                    RequestBody.fromBytes(optimizada));
        } finally {
            client.close();
        }

        return urlPublica(key);
    }

    private S3Client client() {
        String resolvedEndpoint = endpoint.isBlank()
                ? "https://" + accountId + ".r2.cloudflarestorage.com"
                : endpoint.replaceAll("/$", "");
        return S3Client.builder()
                .endpointOverride(java.net.URI.create(resolvedEndpoint))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)))
                .region(Region.of(region))
                // MinIO y R2 funcionan con bucket en el path; evita depender de DNS por bucket.
                .forcePathStyle(true)
                .build();
    }

    /**
     * En MinIO el bucket no existe al primer arranque. Se crea una sola vez y,
     * si publicRead está activo, se le aplica una política de lectura anónima
     * para que <img> pueda cargar las URLs sin firmar.
     */
    private void asegurarBucket(S3Client client) {
        if (bucketReady) {
            return;
        }
        synchronized (this) {
            if (bucketReady) {
                return;
            }
            try {
                client.headBucket(b -> b.bucket(bucket));
            } catch (NoSuchBucketException e) {
                client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            } catch (S3Exception e) {
                if (e.statusCode() != 404) {
                    throw e;
                }
                client.createBucket(CreateBucketRequest.builder().bucket(bucket).build());
            }
            if (publicRead) {
                String policy = """
                        {
                          "Version": "2012-10-17",
                          "Statement": [{
                            "Effect": "Allow",
                            "Principal": {"AWS": ["*"]},
                            "Action": ["s3:GetObject"],
                            "Resource": ["arn:aws:s3:::%s/*"]
                          }]
                        }
                        """.formatted(bucket);
                client.putBucketPolicy(PutBucketPolicyRequest.builder()
                        .bucket(bucket)
                        .policy(policy)
                        .build());
            }
            bucketReady = true;
        }
    }

    private String urlPublica(String key) {
        if (!publicBaseUrl.isBlank()) {
            return publicBaseUrl.replaceAll("/$", "") + "/" + key;
        }
        String base = endpoint.isBlank()
                ? "https://" + accountId + ".r2.cloudflarestorage.com"
                : endpoint.replaceAll("/$", "");
        return base + "/" + bucket + "/" + key;
    }

    void validar(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo está vacío");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La imagen no puede superar 5 MB");
        }
        String tipo = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!tipo.startsWith("image/")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Solo se permiten archivos de imagen");
        }
    }

    /**
     * Redimensiona a un máximo de 1200 px y reencodea en JPEG para que las grillas
     * no descarguen fotos de varios MB.
     */
    byte[] optimizar(byte[] original) throws IOException {
        BufferedImage fuente;
        try (ByteArrayInputStream entrada = new ByteArrayInputStream(original)) {
            fuente = ImageIO.read(entrada);
        }
        if (fuente == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El archivo no es una imagen válida (usá JPG o PNG)");
        }
        int ancho = fuente.getWidth();
        int alto = fuente.getHeight();
        double escala = Math.min(1.0, (double) MAX_DIMENSION / Math.max(ancho, alto));
        int anchoFinal = Math.max(1, (int) Math.round(ancho * escala));
        int altoFinal = Math.max(1, (int) Math.round(alto * escala));

        BufferedImage salida = new BufferedImage(anchoFinal, altoFinal, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = salida.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, anchoFinal, altoFinal);
            g.drawImage(fuente, 0, 0, anchoFinal, altoFinal, null);
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream resultado = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(resultado)) {
            writer.setOutput(ios);
            ImageWriteParam parametros = writer.getDefaultWriteParam();
            parametros.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            parametros.setCompressionQuality(JPEG_QUALITY);
            writer.write(null, new IIOImage(salida, null, null), parametros);
        } finally {
            writer.dispose();
        }
        return resultado.toByteArray();
    }

    private String carpeta(String folder) {
        if (folder == null || folder.isBlank()) {
            return "uploads";
        }
        String limpia = folder.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        return limpia.isEmpty() ? "uploads" : limpia;
    }
}
