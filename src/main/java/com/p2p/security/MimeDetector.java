package com.p2p.security;

import com.p2p.config.AppConfig;
import com.p2p.model.SecurityResult;
import com.p2p.util.FileUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.tika.Tika;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * MIME type detection using Apache Tika
 */
public class MimeDetector {
    private static final Logger logger = LogManager.getLogger(MimeDetector.class);
    private static final Tika TIKA = new Tika();
    private static final Map<String, String> EXTENSION_TO_MIME_MAP = initializeMimeMap();
    
    private final boolean enabled;

    public MimeDetector() {
        this.enabled = AppConfig.getInstance().isMimeDetectionEnabled();
    }

    /**
     * Detect MIME type and compare with extension
     */
    public SecurityResult detect(File file) {
        if (!enabled) {
            logger.debug("MIME detection is disabled");
            return new SecurityResult(SecurityResult.Verdict.SAFE, null, null, null);
        }

        try {
            // Check if file is empty
            if (file.length() == 0) {
                logger.debug("File is empty: {}", file.getName());
                String extension = FileUtil.getExtension(file.getName());
                String expectedMime = EXTENSION_TO_MIME_MAP.getOrDefault(extension.toLowerCase(), 
                        "application/octet-stream");
                
                SecurityResult result = new SecurityResult();
                result.setVerdict(SecurityResult.Verdict.SAFE);
                result.setMessage("Empty file - cannot detect MIME type, using extension-based MIME");
                result.setExpectedMime(expectedMime);
                result.setActualMime("application/octet-stream"); // Empty files have no magic bytes
                result.setExtension(extension);
                return result;
            }

            // Get extension from filename
            String extension = FileUtil.getExtension(file.getName());
            String expectedMime = EXTENSION_TO_MIME_MAP.getOrDefault(extension.toLowerCase(), 
                    "application/octet-stream");

            // Read magic bytes (first 512 bytes)
            byte[] magicBytes = readMagicBytes(file, 512);

            // Detect actual MIME type using Tika
            String actualMime = TIKA.detect(magicBytes, file.getName());
            if (actualMime == null || actualMime.isEmpty()) {
                actualMime = "application/octet-stream";
            }

            logger.debug("File: {}, Extension: {}, Expected MIME: {}, Actual MIME: {}", 
                    file.getName(), extension, expectedMime, actualMime);

            // Compare and determine verdict
            SecurityResult result = compareMimeTypes(expectedMime, actualMime, extension);
            result.setExpectedMime(expectedMime);
            result.setActualMime(actualMime);
            result.setExtension(extension);

            return result;
        } catch (Exception e) {
            logger.error("Error detecting MIME type for file: {}", file.getName(), e);
            SecurityResult result = new SecurityResult();
            result.setVerdict(SecurityResult.Verdict.HIGH);
            result.setMessage("Error detecting MIME type: " + e.getMessage());
            return result;
        }
    }

    /**
     * Read magic bytes from file
     */
    private byte[] readMagicBytes(File file, int maxBytes) throws IOException {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buffer = new byte[maxBytes];
            int bytesRead = fis.read(buffer);
            
            // Handle EOF or empty file
            if (bytesRead == -1 || bytesRead == 0) {
                return new byte[0];
            }
            
            // If read less than maxBytes, create smaller array
            if (bytesRead < maxBytes) {
                byte[] result = new byte[bytesRead];
                System.arraycopy(buffer, 0, result, 0, bytesRead);
                return result;
            }
            return buffer;
        }
    }

    /**
     * Compare expected vs actual MIME types
     */
    private SecurityResult compareMimeTypes(String expectedMime, String actualMime, String extension) {
        SecurityResult result = new SecurityResult();

        // Exact match
        if (expectedMime.equalsIgnoreCase(actualMime)) {
            result.setVerdict(SecurityResult.Verdict.SAFE);
            return result;
        }

        // Check for dangerous mismatches
        if (isDangerousMime(actualMime) && !isDangerousMime(expectedMime)) {
            result.setVerdict(SecurityResult.Verdict.CRITICAL);
            result.setMessage("CRITICAL: File has dangerous MIME type (" + actualMime + 
                    ") but extension suggests safe type (" + expectedMime + ")");
            return result;
        }

        // Check for executable files
        if (isExecutableMime(actualMime) && !isExecutableMime(expectedMime)) {
            result.setVerdict(SecurityResult.Verdict.CRITICAL);
            result.setMessage("CRITICAL: File is executable (" + actualMime + 
                    ") but extension suggests non-executable type");
            return result;
        }

        // Check for similar MIME types (acceptable)
        if (areSimilarMimes(expectedMime, actualMime)) {
            result.setVerdict(SecurityResult.Verdict.MEDIUM);
            result.setMessage("Minor MIME type mismatch but acceptable");
            return result;
        }

        // Suspicious mismatch
        result.setVerdict(SecurityResult.Verdict.HIGH);
        result.setMessage("Suspicious MIME type mismatch detected");
        return result;
    }

    /**
     * Check if MIME type is dangerous
     */
    private boolean isDangerousMime(String mimeType) {
        return mimeType != null && (
                mimeType.contains("executable") ||
                mimeType.contains("x-msdownload") ||
                mimeType.contains("x-dosexec") ||
                mimeType.contains("application/x-executable") ||
                mimeType.contains("application/x-sharedlib")
        );
    }

    /**
     * Check if MIME type is executable
     */
    private boolean isExecutableMime(String mimeType) {
        return mimeType != null && (
                mimeType.contains("executable") ||
                mimeType.contains("x-executable") ||
                mimeType.contains("x-msdownload") ||
                mimeType.contains("x-dosexec")
        );
    }

    /**
     * Check if MIME types are similar (acceptable)
     */
    private boolean areSimilarMimes(String mime1, String mime2) {
        if (mime1 == null || mime2 == null) {
            return false;
        }

        // Same base type
        String base1 = mime1.split("/")[0];
        String base2 = mime2.split("/")[0];
        if (base1.equals(base2)) {
            return true;
        }

        // Common acceptable mismatches
        Map<String, String> acceptableMismatches = new HashMap<>();
        acceptableMismatches.put("text/plain", "application/octet-stream");
        acceptableMismatches.put("application/xml", "text/xml");
        acceptableMismatches.put("image/jpeg", "image/jpg");

        return acceptableMismatches.containsKey(mime1) && 
               acceptableMismatches.get(mime1).equals(mime2) ||
               acceptableMismatches.containsKey(mime2) && 
               acceptableMismatches.get(mime2).equals(mime1);
    }

    /**
     * Initialize common extension to MIME type mapping
     */
    private static Map<String, String> initializeMimeMap() {
        Map<String, String> map = new HashMap<>();
        map.put("pdf", "application/pdf");
        map.put("txt", "text/plain");
        map.put("jpg", "image/jpeg");
        map.put("jpeg", "image/jpeg");
        map.put("png", "image/png");
        map.put("gif", "image/gif");
        map.put("mp4", "video/mp4");
        map.put("mp3", "audio/mpeg");
        map.put("zip", "application/zip");
        map.put("doc", "application/msword");
        map.put("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        map.put("xls", "application/vnd.ms-excel");
        map.put("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        map.put("exe", "application/x-msdownload");
        map.put("dll", "application/x-msdownload");
        map.put("bat", "application/x-msdos-program");
        map.put("sh", "application/x-sh");
        return map;
    }
}

