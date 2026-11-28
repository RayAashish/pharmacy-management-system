package com.raysi.pharmaflow.backup.service;

import com.raysi.pharmaflow.backup.adapter.BackupCloudProperties;
import com.raysi.pharmaflow.common.exception.BusinessRuleException;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

@Service
public class SnapshotCryptoService {

    private static final Logger log = LoggerFactory.getLogger(SnapshotCryptoService.class);
    private static final String DEV_FALLBACK_KEY = "PharmaFlowDevBackupEncryptionMasterKey-2026-LocalVault";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private final BackupCloudProperties properties;
    private final SecureRandom secureRandom = new SecureRandom();
    private SecretKey secretKey = new SecretKeySpec(new byte[32], "AES");

    public SnapshotCryptoService(BackupCloudProperties properties) {
        this.properties = properties;
    }

    @PostConstruct
    void initKey() {
        String raw = properties.getEncryptionMasterKey();
        if (raw == null || raw.isBlank()) {
            log.warn("BACKUP_ENCRYPTION_MASTER_KEY is not set; using deterministic local development AES-256-GCM fallback key.");
            raw = DEV_FALLBACK_KEY;
        }
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha256.digest(raw.trim().getBytes(StandardCharsets.UTF_8));
            this.secretKey = new SecretKeySpec(keyBytes, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize AES-256 backup key", ex);
        }
    }

    public byte[] compressAndEncrypt(byte[] plaintextUtf8) {
        try {
            byte[] compressed = gzip(plaintextUtf8);
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(compressed);

            byte[] output = new byte[GCM_IV_LENGTH + ciphertext.length];
            System.arraycopy(iv, 0, output, 0, GCM_IV_LENGTH);
            System.arraycopy(ciphertext, 0, output, GCM_IV_LENGTH, ciphertext.length);
            return output;
        } catch (Exception ex) {
            throw new BusinessRuleException("BACKUP_ENCRYPTION_FAILED", "Failed to encrypt backup snapshot: " + ex.getMessage());
        }
    }

    public byte[] decryptAndDecompress(byte[] ivPlusCiphertext) {
        if (ivPlusCiphertext.length <= GCM_IV_LENGTH) {
            throw new BusinessRuleException("INVALID_ENCRYPTED_SNAPSHOT", "Corrupted encrypted backup payload.");
        }
        try {
            byte[] iv = Arrays.copyOfRange(ivPlusCiphertext, 0, GCM_IV_LENGTH);
            byte[] ciphertext = Arrays.copyOfRange(ivPlusCiphertext, GCM_IV_LENGTH, ivPlusCiphertext.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] compressed = cipher.doFinal(ciphertext);
            return gunzip(compressed);
        } catch (Exception ex) {
            throw new BusinessRuleException("BACKUP_DECRYPTION_FAILED", "Unable to decrypt backup snapshot (key mismatch or corrupted archive).");
        }
    }

    public String encryptSecret(String plaintext) {
        byte[] encrypted = compressAndEncrypt(plaintext.getBytes(StandardCharsets.UTF_8));
        return java.util.Base64.getEncoder().encodeToString(encrypted);
    }

    public String decryptSecret(String base64Ciphertext) {
        byte[] raw = java.util.Base64.getDecoder().decode(base64Ciphertext);
        return new String(decryptAndDecompress(raw), StandardCharsets.UTF_8);
    }

    public String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static byte[] gzip(byte[] raw) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(raw);
        }
        return baos.toByteArray();
    }

    private static byte[] gunzip(byte[] compressed) throws Exception {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            gzip.transferTo(baos);
            return baos.toByteArray();
        }
    }
}
