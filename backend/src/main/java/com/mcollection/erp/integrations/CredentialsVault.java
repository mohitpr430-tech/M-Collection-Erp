package com.mcollection.erp.integrations;

import com.mcollection.erp.company.CompanyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Credential vault — AES-256-GCM. Master key resolution order:
 *  1. MC_INTEGRATION_MASTER_KEY env var (production path, base64 32 bytes),
 *  2. server-generated key persisted in integration_master_keys (dev fallback;
 *     documented — production deployments must use the env var or a KMS).
 * Plaintext secrets never leave this class except through decrypt() for
 * connector calls; they are never returned by controllers or logged.
 */
@Service
public class CredentialsVault {

    private static final String ENV_KEY = "MC_INTEGRATION_MASTER_KEY";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;

    private final IntegrationMasterKeyRepository keys;
    private final SecureRandom random = new SecureRandom();
    private final byte[] envKey;

    public CredentialsVault(IntegrationMasterKeyRepository keys,
                            @Value("${integrations.master-key:}") String envMasterKey,
                            CompanyRepository companies) {
        this.keys = keys;
        byte[] parsed = null;
        if (envMasterKey != null && !envMasterKey.isBlank()) {
            byte[] raw = Base64.getDecoder().decode(envMasterKey.trim());
            if (raw.length != 32) {
                throw new IllegalArgumentException("MC_INTEGRATION_MASTER_KEY must decode to 32 bytes");
            }
            parsed = raw;
        }
        this.envKey = parsed;
    }

    /** Resolve (or lazily create) the active master key version. */
    public synchronized byte[] masterKey() {
        if (envKey != null) return envKey;
        var existing = keys.findFirstByOrderByKeyVersionDesc();
        if (existing.isPresent()) {
            return Base64.getDecoder().decode(existing.get().getKeyBase64());
        }
        byte[] fresh = new byte[32];
        random.nextBytes(fresh);
        IntegrationMasterKey row = new IntegrationMasterKey();
        row.setKeyVersion(1);
        row.setKeyBase64(Base64.getEncoder().encodeToString(fresh));
        keys.save(row);
        return fresh;
    }

    public int currentKeyVersion() {
        if (envKey != null) return 0;
        return keys.findFirstByOrderByKeyVersionDesc()
                .map(IntegrationMasterKey::getKeyVersion).orElse(1);
    }

    /** Random IV (12 bytes) prefixed to the ciphertext; returns the stored blob. */
    public byte[] encrypt(String secret) {
        try {
            byte[] iv = new byte[IV_LEN];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(masterKey(), "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[IV_LEN + ct.length];
            System.arraycopy(iv, 0, out, 0, IV_LEN);
            System.arraycopy(ct, 0, out, IV_LEN, ct.length);
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Credential encryption failed", e);
        }
    }

    public String decrypt(byte[] blob) {
        try {
            byte[] iv = new byte[IV_LEN];
            System.arraycopy(blob, 0, iv, 0, IV_LEN);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(masterKey(), "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(blob, IV_LEN, blob.length - IV_LEN), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Credential decryption failed", e);
        }
    }

    /** Human-safe preview: kind + last 4 characters only. */
    public String mask(String secret) {
        if (secret == null || secret.length() < 8) return "••••";
        return "••••" + secret.substring(secret.length() - 4);
    }
}
