package com.p2p.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * SHA-256 checksum calculation utility
 */
public class ChecksumUtil {
    private static final Logger logger = LogManager.getLogger(ChecksumUtil.class);
    private static final String ALGORITHM = "SHA-256";

    /**
     * Calculate SHA-256 checksum of a file
     */
    public static String calculateChecksum(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance(ALGORITHM);
            try (FileInputStream fis = new FileInputStream(file)) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = fis.read(buffer)) != -1) {
                    digest.update(buffer, 0, bytesRead);
                }
            }
            byte[] hashBytes = digest.digest();
            return bytesToHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            logger.error("SHA-256 algorithm not available", e);
            throw new IOException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * Calculate SHA-256 checksum of byte array
     */
    public static String calculateChecksum(byte[] data) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance(ALGORITHM);
            digest.update(data);
            byte[] hashBytes = digest.digest();
            return bytesToHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            logger.error("SHA-256 algorithm not available", e);
            throw new IOException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * Convert byte array to hexadecimal string
     */
    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    /**
     * Verify checksum matches
     */
    public static boolean verifyChecksum(File file, String expectedChecksum) throws IOException {
        String actualChecksum = calculateChecksum(file);
        boolean matches = actualChecksum.equalsIgnoreCase(expectedChecksum);
        if (!matches) {
            logger.warn("Checksum mismatch. Expected: {}, Actual: {}", expectedChecksum, actualChecksum);
        }
        return matches;
    }
}

