package com.boot.mcp.security.internal;

import lombok.experimental.UtilityClass;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Locale;

/**
 * Loads an X.509 RSA public key from a {@code .pem} filesystem or {@code classpath:} path.
 */
@UtilityClass
class KeyLoader {

    static RSAPublicKey loadPublicKey(String pemPath) {
        if (pemPath == null || pemPath.isBlank()) {
            throw new IllegalArgumentException("Please provide a valid .pem file path.");
        }
        if (!pemPath.trim().toLowerCase(Locale.ROOT).endsWith(".pem")) {
            throw new IllegalArgumentException("""
                    Only .pem key files are supported: %s\
                    """.formatted(pemPath));
        }
        try {
            String pem = readKey(pemPath.trim())
                    .replaceAll("-----BEGIN [^-]+-----", "")
                    .replaceAll("-----END [^-]+-----", "")
                    .replaceAll("\\s+", "");
            byte[] decoded = Base64.getDecoder().decode(pem);
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(decoded));
        } catch (IOException | NoSuchAlgorithmException | InvalidKeySpecException | IllegalArgumentException ex) {
            throw new IllegalStateException("""
                    Failed to load RSA public key from path: %s\
                    """.formatted(pemPath), ex);
        }
    }

    private static String readKey(String keyPath) throws IOException {
        if (keyPath.startsWith("classpath:")) {
            return readResource(keyPath.substring("classpath:".length()));
        }
        Path path = Path.of(keyPath);
        if (Files.exists(path)) {
            return Files.readString(path, StandardCharsets.UTF_8);
        }
        if (!path.isAbsolute()) {
            Path parentRelative = Path.of("..", keyPath).normalize();
            if (Files.exists(parentRelative)) {
                return Files.readString(parentRelative, StandardCharsets.UTF_8);
            }
        }
        return readResource(keyPath);
    }

    private static String readResource(String resourcePath) throws IOException {
        String normalized = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
        try (InputStream is = KeyLoader.class.getClassLoader().getResourceAsStream(normalized)) {
            if (is == null) {
                throw new IOException("""
                        Key not found in classpath or filesystem: %s\
                        """.formatted(resourcePath));
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
