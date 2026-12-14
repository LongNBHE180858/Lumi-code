package com.lumi.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM encryption at rest, HMAC-SHA256 blind indexing, and safe display masking
 * for sensitive instructor tax and banking identifiers (Decree 13/2023/ND-CP).
 */
@Component
public class SensitiveDataCipher {

    private static final String AES_TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final String PREFIX = "v1:";

    private final SecretKeySpec aesKey;
    private final SecretKeySpec hmacKey;
    private final SecureRandom secureRandom = new SecureRandom();

    public SensitiveDataCipher(
        @Value("${lumi.security.tax-encryption-key:${jhipster.security.authentication.jwt.base64-secret}}") String secret
    ) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("lumi.security.tax-encryption-key phải có ít nhất 32 ký tự");
        }
        this.aesKey = new SecretKeySpec(sha256("lumi-tax-aes-256:" + secret), "AES");
        this.hmacKey = new SecretKeySpec(sha256("lumi-tax-hmac-256:" + secret), "HmacSHA256");
    }

    public String encrypt(String plainText) {
        if (plainText == null || plainText.isBlank()) {
            return null;
        }
        try {
            byte[] iv = new byte[GCM_IV_BYTES];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(AES_TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.trim().getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể mã hóa dữ liệu nhạy cảm", ex);
        }
    }

    public String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isBlank()) {
            return null;
        }
        try {
            if (!cipherText.startsWith(PREFIX)) {
                throw new IllegalArgumentException("Định dạng dữ liệu mã hóa không hợp lệ");
            }
            String[] parts = cipherText.substring(PREFIX.length()).split(":", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("Định dạng dữ liệu mã hóa không hợp lệ");
            }
            byte[] iv = Base64.getDecoder().decode(parts[0]);
            byte[] encrypted = Base64.getDecoder().decode(parts[1]);
            Cipher cipher = Cipher.getInstance(AES_TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plain = cipher.doFinal(encrypted);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể giải mã dữ liệu nhạy cảm", ex);
        }
    }

    public String hashNationalId(String nationalId) {
        if (nationalId == null || nationalId.isBlank()) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(hmacKey);
            byte[] digest = mac.doFinal(("national-id:" + nationalId.trim()).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể tạo mã băm định danh", ex);
        }
    }

    public String mask(String plainText) {
        if (plainText == null || plainText.isBlank()) {
            return null;
        }
        String clean = plainText.trim();
        if (clean.length() <= 4) {
            return "*".repeat(clean.length());
        }
        int visible = 4;
        return "*".repeat(clean.length() - visible) + clean.substring(clean.length() - visible);
    }

    public String decryptAndMask(String cipherText) {
        if (cipherText == null || cipherText.isBlank()) {
            return null;
        }
        return mask(decrypt(cipherText));
    }

    private static byte[] sha256(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể khởi tạo khóa SHA-256", ex);
        }
    }
}
