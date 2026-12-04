package org.example.util;

import org.springframework.stereotype.Component;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Arrays;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Uses PBKDF2 with HMAC-SHA256: new hashes use 210,000 iterations, a 16-byte random salt,
 * and a 256-bit (32-byte) output.
 *
 * PBKDF2 is the password-hashing algorithm it uses.
 * PBKDF2 (Password-Based Key Derivation Function 2) turns a password and salt into calculated bytes.
 * HMAC-SHA256 is the calculation PBKDF2 repeats internally: HMAC combines a secret key with a
 * message using the SHA-256 hash function. Here, the password supplies that key.
 * SHA-256 is the underlying hash function; HMAC-SHA256 uses it, and PBKDF2 repeatedly uses HMAC-SHA256.
 * Iterations are repeated calculation steps; 210,000 steps make each password guess take more work.
 * A salt is random data generated for each new hash. Its 16 bytes (128 bits) help make identical
 * passwords produce different hashes. The salt is stored with the hash and does not need to be secret.
 * The 256-bit output is the calculated hash we store, not a limit on the password's length.
 *
 * Stores a password's calculated hash instead of the password itself. PBKDF2 deliberately takes
 * work to calculate, slowing down attempts to guess passwords if stored hashes are stolen.
 * Login repeats the calculation with the supplied password and compares the results.
 * Hashing is one-way: there is no decryption step to recover the original password.
 */
@Component
public final class PasswordHasher {
    // Controls how much repeated work PBKDF2 performs for each password calculation.
    private static final int ITERATIONS = 210_000;
    // A salt is random data added to the calculation; it is stored openly alongside the hash.
    private static final int SALT_BYTES = 16;
    // The calculated result is 256 bits, or 32 bytes. This is not the password's length.
    private static final int KEY_BITS = 256;
    // Generates random salt bytes using a generator intended for security-sensitive uses.
    private final SecureRandom random = new SecureRandom();

    /**
     * Each new password hash gets a fresh salt, so users with the same password normally have
     * different stored hashes. This prevents reusing one precomputed guess across all users.
     * Storage format: {@code pbkdf2_sha256$iterations$salt$hash}, with Base64 byte fields.
     */
    public String hash(String password) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        // Calculate the hash using this password, this salt, and the configured amount of work.
        byte[] hash = derive(password, salt, ITERATIONS);
        // Keep the settings needed for login. Base64 turns bytes into text; it is not encryption.
        // Dollar signs separate the algorithm name, iteration count, salt, and calculated hash.
        return "pbkdf2_sha256$" + ITERATIONS + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    /** The same password, salt, and settings always produce the same calculated bytes. */
    private byte[] derive(String password, byte[] salt, int iterations) {
        char[] characters = password.toCharArray();
        // Packages the inputs for Java's PBKDF2 implementation, including the desired output size.
        PBEKeySpec specification = new PBEKeySpec(characters, salt, iterations, KEY_BITS);
        // PBEKeySpec keeps its own copy, so erase this temporary character array now.
        // This does not erase the original password String, which cannot be modified.
        Arrays.fill(characters, '\0');
        try {
            // Run PBKDF2 using HMAC-SHA256 internally and return the calculated bytes.
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(specification).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Password hashing is unavailable in this Java runtime.", e);
        } finally {
            // Erase the specification's password copy whether the calculation succeeds or fails.
            specification.clearPassword();
        }
    }

    /**
     * Checks a login attempt using the stored salt and iteration count. Calling hash() instead
     * would generate a new salt, so even the correct password would normally give a different result.
     */
    public boolean verify(String password, String encodedHash) {
        if (password == null || encodedHash == null) {
            return false;
        }
        try {
            // Split the stored format at literal dollar signs; -1 preserves empty fields for validation.
            String[] parts = encodedHash.split("\\$", -1);
            // Reject missing fields or an algorithm this class does not support.
            if (parts.length != 4 || !"pbkdf2_sha256".equals(parts[0])) {
                return false;
            }
            int iterations = Integer.parseInt(parts[1]);
            // Reject too little work or an excessive amount that could make verification very slow.
            if (iterations < 10_000 || iterations > 1_000_000) {
                return false;
            }
            // Convert the stored text back into the original salt and hash bytes.
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            // Check the expected sizes: a 16-byte salt and a 32-byte hash (8 bits per byte).
            if (salt.length != SALT_BYTES || expected.length != KEY_BITS / 8) {
                return false;
            }
            // Recalculate from the supplied password and compare with the stored hash.
            // isEqual avoids stopping at the first different byte, reducing timing clues.
            return MessageDigest.isEqual(expected, derive(password, salt, iterations));
        } catch (IllegalArgumentException e) {
            // Invalid numbers or Base64 mean the stored value cannot be verified.
            return false;
        }
    }
}
