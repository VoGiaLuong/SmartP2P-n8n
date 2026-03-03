package com.p2p.security;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.util.regex.Pattern;

/**
 * Filename and path validation
 */
public class FileValidator {
    private static final Logger logger = LogManager.getLogger(FileValidator.class);
    private static final Pattern ILLEGAL_CHARS = Pattern.compile("[<>:\"|?*\\\\]");
    private static final Pattern PATH_TRAVERSAL = Pattern.compile("\\.\\./|\\.\\.\\\\");
    private static final Pattern WINDOWS_RESERVED = Pattern.compile(
            "^(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(\\..*)?$", Pattern.CASE_INSENSITIVE);

    /**
     * Validate filename
     */
    public boolean isValidFilename(String filename) {
        if (filename == null || filename.isEmpty()) {
            return false;
        }

        // Check for illegal characters
        if (ILLEGAL_CHARS.matcher(filename).find()) {
            logger.warn("Filename contains illegal characters: {}", filename);
            return false;
        }

        // Check for path traversal
        if (PATH_TRAVERSAL.matcher(filename).find()) {
            logger.warn("Filename contains path traversal: {}", filename);
            return false;
        }

        // Check for Windows reserved names
        String nameWithoutExt = filename.contains(".") ? 
                filename.substring(0, filename.lastIndexOf('.')) : filename;
        if (WINDOWS_RESERVED.matcher(nameWithoutExt).matches()) {
            logger.warn("Filename is a Windows reserved name: {}", filename);
            return false;
        }

        // Check length (Windows max is 255)
        if (filename.length() > 255) {
            logger.warn("Filename too long: {}", filename);
            return false;
        }

        return true;
    }

    /**
     * Validate file path
     */
    public boolean isValidPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }

        // Check for path traversal
        if (PATH_TRAVERSAL.matcher(path).find()) {
            logger.warn("Path contains path traversal: {}", path);
            return false;
        }

        // Extract filename and validate
        String filename = new File(path).getName();
        return isValidFilename(filename);
    }

    /**
     * Sanitize filename
     */
    public String sanitizeFilename(String filename) {
        if (filename == null) {
            return "unnamed";
        }

        // Remove illegal characters
        String sanitized = ILLEGAL_CHARS.matcher(filename).replaceAll("_");
        
        // Remove path traversal
        sanitized = PATH_TRAVERSAL.matcher(sanitized).replaceAll("");

        // Truncate if too long
        if (sanitized.length() > 255) {
            int lastDot = sanitized.lastIndexOf('.');
            if (lastDot > 0) {
                String name = sanitized.substring(0, lastDot);
                String ext = sanitized.substring(lastDot);
                sanitized = name.substring(0, 255 - ext.length()) + ext;
            } else {
                sanitized = sanitized.substring(0, 255);
            }
        }

        return sanitized;
    }
}

