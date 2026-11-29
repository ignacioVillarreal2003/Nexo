package com.nexo.authentication.application.security;

import com.nexo.authentication.domain.config.ApplicationProperties;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Holds the RSA key that signs tokens and the public keys that still verify them.
 * <p>
 * Rotation: deploy the new private key in {@code JWT_PRIVATE_KEY} and the previous public key in
 * {@code JWT_PREVIOUS_PUBLIC_KEYS}; tokens signed with the old key keep validating (and the JWKS keeps
 * publishing it) until they expire, after which the old public key can be removed.
 */
@Component
@Getter
@Slf4j
public class JsonWebTokenKeyManager {

    static final int MINIMUM_KEY_BITS = 2048;

    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final String keyId;
    private final Map<String, RSAPublicKey> verificationKeys;

    public JsonWebTokenKeyManager(ApplicationProperties properties) {
        ApplicationProperties.Security.JsonWebToken config = properties.security().jwt();
        String configured = config.privateKey();
        KeyPair pair;
        if (StringUtils.hasText(configured)) {
            pair = loadKeyPair(configured.trim());
            log.info("Loaded configured RSA signing key");
        } else if (config.allowEphemeralKey()) {
            pair = generateEphemeral();
            log.warn("JWT_PRIVATE_KEY is not configured; generated an EPHEMERAL RSA key pair (development only). "
                    + "Issued tokens will not survive a restart.");
        } else {
            throw new IllegalStateException("JWT_PRIVATE_KEY is required: configure the RSA signing key "
                    + "(PKCS#8, at least " + MINIMUM_KEY_BITS + " bits)");
        }
        this.privateKey = (RSAPrivateKey) pair.getPrivate();
        this.publicKey = (RSAPublicKey) pair.getPublic();
        requireStrength(this.publicKey);
        this.keyId = deriveKeyId(this.publicKey);

        Map<String, RSAPublicKey> keys = new LinkedHashMap<>();
        keys.put(keyId, publicKey);
        for (String previous : config.previousPublicKeys()) {
            RSAPublicKey key = loadPublicKey(previous.trim());
            requireStrength(key);
            keys.putIfAbsent(deriveKeyId(key), key);
        }
        this.verificationKeys = Collections.unmodifiableMap(keys);
        if (keys.size() > 1) {
            log.info("Accepting tokens signed with {} previous key(s) during a key rotation", keys.size() - 1);
        }
    }

    /** The public key that verifies a token signed with the given key id, if it is still trusted. */
    public Optional<RSAPublicKey> verificationKey(String kid) {
        return kid == null ? Optional.empty() : Optional.ofNullable(verificationKeys.get(kid));
    }

    public List<Map<String, Object>> toPublicJsonWebKeys() {
        return verificationKeys.entrySet().stream().map(e -> toJsonWebKey(e.getKey(), e.getValue())).toList();
    }

    public Map<String, Object> toPublicJsonWebKey() {
        return toJsonWebKey(keyId, publicKey);
    }

    private static Map<String, Object> toJsonWebKey(String kid, RSAPublicKey key) {
        Map<String, Object> jsonWebKey = new LinkedHashMap<>();
        jsonWebKey.put("kty", "RSA");
        jsonWebKey.put("use", "sig");
        jsonWebKey.put("alg", "RS256");
        jsonWebKey.put("kid", kid);
        jsonWebKey.put("n", base64Url(key.getModulus()));
        jsonWebKey.put("e", base64Url(key.getPublicExponent()));
        return jsonWebKey;
    }

    private static void requireStrength(RSAPublicKey key) {
        if (key.getModulus().bitLength() < MINIMUM_KEY_BITS) {
            throw new IllegalStateException("JWT keys must be at least " + MINIMUM_KEY_BITS + " bits long");
        }
    }

    private static KeyPair loadKeyPair(String configured) {
        try {
            byte[] der = toDer(configured);
            RSAPrivateKey key = (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(der));
            if (!(key instanceof RSAPrivateCrtKey crtKey)) {
                throw new IllegalStateException("JWT private key must be a full RSA CRT key (PKCS#8)");
            }
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent()));
            return new KeyPair(publicKey, key);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Invalid JWT_PRIVATE_KEY: expected an RSA PKCS#8 key as PEM, base64 PEM or base64 DER", e);
        }
    }

    private static RSAPublicKey loadPublicKey(String configured) {
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(toDer(configured)));
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Invalid JWT_PREVIOUS_PUBLIC_KEYS entry: expected an RSA public key as PEM or base64 DER", e);
        }
    }

    private static byte[] toDer(String configured) {
        String value = configured;
        if (!value.contains("-----BEGIN")) {
            byte[] decoded = Base64.getMimeDecoder().decode(value.replaceAll("\\s", ""));
            String asText = new String(decoded, StandardCharsets.US_ASCII);
            if (asText.contains("-----BEGIN")) {
                value = asText;
            } else {
                return decoded;
            }
        }
        String base64 = value
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(base64);
    }

    private static KeyPair generateEphemeral() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(MINIMUM_KEY_BITS);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to generate an RSA key pair", e);
        }
    }

    private static String deriveKeyId(RSAPublicKey publicKey) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded());
            return HexFormat.of().formatHex(Arrays.copyOf(digest, 8));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to derive JWT key id", e);
        }
    }

    private static String base64Url(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            bytes = Arrays.copyOfRange(bytes, 1, bytes.length);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
