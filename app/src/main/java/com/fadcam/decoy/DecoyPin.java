package com.fadcam.decoy;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * Salted, iterated SHA-256 for the decoy PIN. Pure Java. This is concealment, not encryption:
 * a 4-8 digit PIN can always be brute-forced by someone who has the device storage.
 */
public final class DecoyPin {

    private static final int ITERATIONS = 20_000;

    private DecoyPin() {}

    public static String newSalt() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        return toHex(b);
    }

    public static String hash(String salt, String pin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] cur = (salt + ":" + pin).getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < ITERATIONS; i++) {
                md.reset();
                md.update(cur);
                cur = md.digest();
            }
            return toHex(cur);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean verify(String salt, String expectedHash, String pin) {
        if (salt == null || expectedHash == null || pin == null) return false;
        return MessageDigest.isEqual(
                hash(salt, pin).getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8));
    }

    /** PIN rules: 4 to 8 digits. */
    public static boolean isValidFormat(String pin) {
        return pin != null && pin.matches("\\d{4,8}");
    }

    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
