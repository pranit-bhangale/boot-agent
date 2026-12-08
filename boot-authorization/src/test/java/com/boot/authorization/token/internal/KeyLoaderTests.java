package com.boot.authorization.token.internal;

import com.boot.authorization.shared.api.AuthServerProperties;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeyLoaderTests {

    @TempDir
    Path tempDir;

    @Test
    void loadsRsaKeypairFromPemFilePaths() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair pair = gen.generateKeyPair();

        Path pubFile = tempDir.resolve("public.pem");
        Path privFile = tempDir.resolve("private.pem");

        Files.writeString(pubFile, toPem("PUBLIC KEY", pair.getPublic().getEncoded()), StandardCharsets.UTF_8);
        Files.writeString(privFile, toPem("PRIVATE KEY", pair.getPrivate().getEncoded()), StandardCharsets.UTF_8);

        AuthServerProperties props = new AuthServerProperties(
                "http://localhost:9000",
                "boot-mcp",
                null,
                null,
                new AuthServerProperties.JwkSpec("pem-kid", pubFile.toString(), privFile.toString(), "", "", true),
                Map.of()
        );

        RSAKey resolved = new ConfigurableRsaKeyProvider(props).resolveSigningKey();
        assertThat(resolved.getKeyID()).isEqualTo("pem-kid");
        assertThat(resolved.toRSAPublicKey()).isEqualTo(pair.getPublic());
        assertThat(resolved.toRSAPrivateKey()).isEqualTo(pair.getPrivate());
    }

    private static String toPem(String type, byte[] der) {
        String base64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.UTF_8)).encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + base64 + "\n-----END " + type + "-----\n";
    }

    @Test
    void rejectsNonPemOrMissingKeyPath() {
        assertThatThrownBy(() -> KeyLoader.loadPrivateKey("/tmp/secret.txt"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(".pem");

        assertThatThrownBy(() -> KeyLoader.loadPublicKey(tempDir.resolve("missing.pem").toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("missing.pem");
    }

    @Test
    void rejectsMissingKeysWhenEphemeralFallbackIsDisabled() {
        AuthServerProperties props = new AuthServerProperties(
                "http://localhost:9000",
                "boot-mcp",
                null,
                null,
                new AuthServerProperties.JwkSpec("prod-kid", "", "", "", "", false),
                Map.of()
        );

        assertThatThrownBy(() -> new ConfigurableRsaKeyProvider(props).resolveSigningKey())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ephemeral");
    }
}
