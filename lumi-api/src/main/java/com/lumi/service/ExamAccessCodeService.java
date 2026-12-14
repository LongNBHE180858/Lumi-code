package com.lumi.service;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Sinh mã 6 chữ số an toàn, mã hóa AES-GCM (lưu nonce + ciphertext trong 1 cột)
 * và giới hạn số lần nhập sai theo (studentId, examId).
 */
@Component
public class ExamAccessCodeService {

    private static final String ALGORITHM = "AES/GCM/NoPadding";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCKOUT_WINDOW = Duration.ofMinutes(5);

    private final SecureRandom secureRandom = new SecureRandom();
    private final SecretKeySpec keySpec;
    private final Map<String, FailureWindow> failureTracker = new ConcurrentHashMap<>();

    private record FailureWindow(int count, Instant windowStart) {}

    public ExamAccessCodeService(@Value("${application.exam.access-code-secret:lumi-exam-access-code-aes-gcm-secret-2026}") String secret) {
        this.keySpec = deriveKey(secret);
    }

    private SecretKeySpec deriveKey(String secret) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha.digest(secret.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể khởi tạo khóa mã hóa mã kiểm tra", ex);
        }
    }

    public String generateSixDigitCode() {
        return String.format("%06d", secureRandom.nextInt(1_000_000));
    }

    public String encrypt(String plainCode) {
        if (plainCode == null || plainCode.isBlank()) {
            return null;
        }
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            secureRandom.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] ciphertext = cipher.doFinal(plainCode.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.allocate(nonce.length + ciphertext.length);
            buffer.put(nonce);
            buffer.put(ciphertext);
            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể mã hóa mã kiểm tra", ex);
        }
    }

    public String decrypt(String encrypted) {
        if (encrypted == null || encrypted.isBlank()) {
            return null;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(encrypted);
            if (combined.length <= NONCE_LENGTH) {
                return null;
            }
            byte[] nonce = new byte[NONCE_LENGTH];
            byte[] ciphertext = new byte[combined.length - NONCE_LENGTH];
            System.arraycopy(combined, 0, nonce, 0, NONCE_LENGTH);
            System.arraycopy(combined, NONCE_LENGTH, ciphertext, 0, ciphertext.length);

            Cipher cipher = Cipher.getInstance(ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] plain = cipher.doFinal(ciphertext);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return null;
        }
    }

    public void verifyForStudent(Long studentId, Long examId, String rawInput, String encrypted) {
        if (encrypted == null || encrypted.isBlank()) {
            return;
        }
        String key = studentId + ":" + examId;
        Instant now = Instant.now();
        FailureWindow current = failureTracker.get(key);
        if (current != null && Duration.between(current.windowStart(), now).compareTo(LOCKOUT_WINDOW) < 0) {
            if (current.count() >= MAX_FAILED_ATTEMPTS) {
                throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Bạn đã nhập sai mã quá nhiều lần. Vui lòng thử lại sau ít phút."
                );
            }
        } else if (current != null) {
            failureTracker.remove(key);
            current = null;
        }

        String normalized = rawInput == null ? "" : rawInput.trim();
        if (!normalized.matches("\\d{6}")) {
            recordFailure(key, current, now);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bài kiểm tra yêu cầu nhập đúng mã gồm 6 chữ số.");
        }

        String expected = decrypt(encrypted);
        if (
            expected == null ||
            !MessageDigest.isEqual(normalized.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))
        ) {
            recordFailure(key, current, now);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Mã vào bài kiểm tra không chính xác.");
        }
        failureTracker.remove(key);
    }

    private void recordFailure(String key, FailureWindow current, Instant now) {
        if (current == null || Duration.between(current.windowStart(), now).compareTo(LOCKOUT_WINDOW) >= 0) {
            failureTracker.put(key, new FailureWindow(1, now));
        } else {
            failureTracker.put(key, new FailureWindow(current.count() + 1, current.windowStart()));
        }
    }
}
