package com.boot.authorization.token.internal;

import lombok.experimental.UtilityClass;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Locale;

/**
 * Loads RSA PKCS#8 private keys and X.509 public keys from {@code .pem} filesystem paths,
 * {@code classpath:} locations, or inline PEM strings.
 */
@UtilityClass
class KeyLoader {

    static RSAPrivateKey loadPrivateKey(String pemPath) {
        return loadAndParse(pemPath, "private", KeyLoader::parsePrivateKey);
    }

    static RSAPublicKey loadPublicKey(String pemPath) {
        return loadAndParse(pemPath, "public", KeyLoader::parsePublicKey);
    }

    private static <T> T loadAndParse(String pemPath, String keyKind, PemParser<T> parser) {
        validatePemFile(pemPath);
        try {
            return parser.parse(readKey(pemPath));
        } catch (IOException | NoSuchAlgorithmException | InvalidKeySpecException | IllegalArgumentException ex) {
            throw new IllegalStateException("""
                    Failed to load RSA %s key from path: %s\
                    """.formatted(keyKind, pemPath), ex);
        }
    }

    @FunctionalInterface
    private interface PemParser<T> {
        T parse(String pemContent) throws NoSuchAlgorithmException, InvalidKeySpecException;
    }

    private static void validatePemFile(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("Please provide a valid .pem file path.");
        }
        if (!path.trim().toLowerCase(Locale.ROOT).endsWith(".pem")) {
            throw new IllegalArgumentException("""
                    Only .pem key files are supported: %s\
                    """.formatted(path));
        }
    }

    private static String readKey(String keyPath) throws IOException {
        String trimmed = keyPath.trim();
        if (trimmed.startsWith("classpath:")) return readKeyFromResource(trimmed.substring("classpath:".length()));
        Path path = Path.of(trimmed);
        if (Files.exists(path)) return Files.readString(path, StandardCharsets.UTF_8);
        if (!path.isAbsolute()) {
            Path parentRelative = Path.of("..", trimmed).normalize();
            if (Files.exists(parentRelative)) return Files.readString(parentRelative, StandardCharsets.UTF_8);
        }
        return readKeyFromResource(trimmed);
    }

    static RSAPrivateKey parsePrivateKey(String pemContent) throws NoSuchAlgorithmException, InvalidKeySpecException {
        byte[] decoded = Base64.getDecoder().decode(stripPemHeaders(pemContent));
        return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(decoded));
    }

    private static String readKeyFromResource(String resourcePath) throws IOException {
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

    private static String stripPemHeaders(String pem) {
        return pem
                .replaceAll("-----BEGIN [^-]+-----", "")
                .replaceAll("-----END [^-]+-----", "")
                .replaceAll("\\s+", "");
    }

    static RSAPublicKey parsePublicKey(String pemContent) throws NoSuchAlgorithmException, InvalidKeySpecException {
        byte[] decoded = Base64.getDecoder().decode(stripPemHeaders(pemContent));
        return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(decoded));
    }
}
