package com.commitwise.bank;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Owns the secret key used for account-number fingerprinting.
 *
 * <p>Fingerprints are {@code HMAC-SHA-256(key, userId + "|" + normalizedAccountNumber)}
 * hex-encoded, so account numbers are never persisted or transmitted in
 * plaintext, and duplicates are detected by fingerprint equality. The key
 * never leaves this component: it is generated once with {@link SecureRandom},
 * stored atomically in its own file (or supplied via the
 * {@code COMMITWISE_ACCOUNT_KEY} environment override), and never logged.</p>
 *
 * <h2>Key identity and rotation</h2>
 *
 * <p>Every fingerprint is tagged with the id of the key that produced it.
 * The key id is itself a derived value — SHA-256 of the key bytes, first
 * 16 hex characters — so it is <em>self-authenticating</em>: two
 * components holding the same key always compute the same id, and a
 * different key always produces a different id. On startup, if stored
 * fingerprints reference a key id different from the active one, those
 * fingerprints are treated as legacy (untrusted) and duplicate detection
 * falls back to the conservative bank-name + last-four policy for them —
 * old fingerprints are never trusted under a new key.</p>
 *
 * <h2>Rotation</h2>
 *
 * <ul>
 *   <li><b>Deliberate rotation:</b> stop the backend, move or delete the
 *       key file (or change the env override), restart. A new key is
 *       generated with a new id; existing fingerprints no longer match the
 *       active id and fall back to conservative matching. Data is not
 *       lost — duplicate detection simply becomes stricter for the
 *       affected records.</li>
 *   <li><b>Key loss:</b> identical outcome — a fresh key has a different
 *       id, so all old fingerprints become untrusted. Duplicates between
 *       two old records remain detectable (their fingerprints are still
 *       equal to each other and share a foreign key id; the store compares
 *       key-id-tagged fingerprints as pairs for this reason).</li>
 * </ul>
 *
 * <h2>File safety</h2>
 *
 * <ul>
 *   <li>Creation is atomic: new bytes go to a temp sibling, which is moved
 *       into place with ATOMIC_MOVE (plain-replace fallback).</li>
 *   <li>An existing key file is never overwritten because of a read
 *       failure — unreadable existing files abort startup with a clear
 *       error instead of silently regenerating.</li>
 *   <li>An invalid {@code COMMITWISE_ACCOUNT_KEY} override (not valid
 *       Base64, or fewer than 32 bytes once decoded) also aborts startup
 *       loudly rather than falling back to a replacement key.</li>
 * </ul>
 */
@Component
public class AccountFingerprintKey {

    private static final Logger log = LoggerFactory.getLogger(AccountFingerprintKey.class);
    private static final int KEY_BYTES = 32;
    private static final String KEY_FILE = "account-key.bin";
    private static final String ENV_OVERRIDE = "COMMITWISE_ACCOUNT_KEY";

    private final byte[] key;
    private final String keyId;

    public AccountFingerprintKey(@Value("${commitwise.data-dir}") String dataDir) {
        this.key = loadOrCreate(Path.of(dataDir, KEY_FILE));
        this.keyId = deriveKeyId(this.key);
        log.info("Account fingerprint key active (id {})", keyId);
    }

    /**
     * Fingerprint of a normalized account number for one user. The key id
     * prefix tags which key produced the value, so untrusted-version
     * fingerprints can be identified on load. Deterministic for the same
     * key + inputs.
     */
    public String fingerprint(Long userId, String normalizedAccountNumber) {
        String message = userId + "|" + normalizedAccountNumber;
        return keyId + ":" + hmacHex(message);
    }

    /** The active key's id (16 hex chars). */
    public String keyId() {
        return keyId;
    }

    /** True when a stored fingerprint's key-id tag matches the active key. */
    public boolean matchesActiveKey(String storedFingerprint) {
        if (storedFingerprint == null || storedFingerprint.isBlank()) {
            return false;
        }
        int separator = storedFingerprint.indexOf(':');
        if (separator != keyId.length()) {
            return false;
        }
        return storedFingerprint.regionMatches(0, keyId, 0, keyId.length());
    }

    private byte[] loadOrCreate(Path file) {
        String override = System.getenv(ENV_OVERRIDE);
        if (override != null && !override.isBlank()) {
            return decodeOverride(override);
        }
        if (Files.exists(file)) {
            byte[] existing = readExisting(file);
            if (existing.length >= 32) {
                return existing;
            }
            // A too-short existing key is corrupt data, not a missing key:
            // fail loudly. Never overwrite a present-but-bad file.
            throw new IllegalStateException("Account fingerprint key file "
                    + file + " is corrupt (too short); refusing to overwrite it. "
                    + "Restore or delete the file manually to rotate the key.");
        }
        byte[] fresh = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(fresh);
        writeAtomic(file, fresh);
        log.info("Generated new account fingerprint key at {}", file);
        return fresh;
    }

    /** Package-private for direct unit testing of the failure paths. */
    static byte[] decodeOverride(String override) {
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(override.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(ENV_OVERRIDE + " is set but is not "
                    + "valid Base64; refusing to start with a replacement key. "
                    + "Fix or remove the override to continue.", e);
        }
        if (decoded.length < 32) {
            throw new IllegalStateException(ENV_OVERRIDE + " decodes to fewer "
                    + "than 32 bytes; refusing to start with a replacement key. "
                    + "Fix or remove the override to continue.");
        }
        return decoded;
    }

    private static byte[] readExisting(Path file) {
        try {
            byte[] bytes = Files.readAllBytes(file);
            if (bytes.length < 32) {
                return bytes; // caller decides: corrupt present file
            }
            return bytes;
        } catch (IOException e) {
            // A PRESENT but unreadable file must never trigger regeneration.
            throw new IllegalStateException("Account fingerprint key file "
                    + file + " exists but could not be read; refusing to overwrite "
                    + "it. Restore the file or fix its permissions to continue.", e);
        }
    }

    private static void writeAtomic(Path file, byte[] bytes) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temp, bytes);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException atomicUnsupported) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not create account fingerprint "
                    + "key file " + file, e);
        }
    }

    private String hmacHex(String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            byte[] digest = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            // HmacSHA256 + a valid key cannot fail in practice.
            throw new IllegalStateException("HMAC computation failed", e);
        }
    }

    /**
     * Key id: SHA-256 of the key bytes, first 16 hex chars. Two holders of
     * the same key derive the same id; any different key derives a
     * different id with overwhelming probability.
     */
    private static String deriveKeyId(byte[] keyBytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(keyBytes);
            StringBuilder hex = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                hex.append(Character.forDigit((hash[i] >> 4) & 0xF, 16));
                hex.append(Character.forDigit(hash[i] & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Key id derivation failed", e);
        }
    }
}
