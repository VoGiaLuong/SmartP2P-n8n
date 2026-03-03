package com.p2p.security;

import com.p2p.config.AppConfig;
import com.p2p.model.SecurityResult;
import com.p2p.storage.StorageManager;
import com.p2p.util.FileUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * Comprehensive security checking
 */
public class SecurityChecker {
    private static final Logger logger = LogManager.getLogger(SecurityChecker.class);
    private final MimeDetector mimeDetector;
    private final FileValidator fileValidator;
    private final StorageManager storageManager;
    private final AppConfig config;

    public SecurityChecker(StorageManager storageManager) {
        this.mimeDetector = new MimeDetector();
        this.fileValidator = new FileValidator();
        this.storageManager = storageManager;
        this.config = AppConfig.getInstance();
    }

    /**
     * Perform comprehensive security check
     */
    public SecurityResult checkFile(File file) {
        SecurityResult result = new SecurityResult();

        // 1. File existence check
        if (!file.exists() || !file.isFile()) {
            result.setVerdict(SecurityResult.Verdict.HIGH);
            result.setMessage("File does not exist or is not a regular file");
            return result;
        }

        if (!file.canRead()) {
            result.setVerdict(SecurityResult.Verdict.HIGH);
            result.setMessage("File is not readable");
            return result;
        }

        // 2. Filename validation
        if (!fileValidator.isValidFilename(file.getName())) {
            result.setVerdict(SecurityResult.Verdict.HIGH);
            result.setMessage("Invalid filename: " + file.getName());
            return result;
        }

        // 3. File size check
        long maxFileSize = config.getMaxFileSize();
        if (file.length() > maxFileSize) {
            result.setVerdict(SecurityResult.Verdict.HIGH);
            result.setMessage("File size exceeds maximum allowed size: " + 
                    FileUtil.formatFileSize(maxFileSize));
            return result;
        }

        // 4. MIME detection (Level 1 core feature)
        SecurityResult mimeResult = mimeDetector.detect(file);
        result.setVerdict(mimeResult.getVerdict());
        result.setExpectedMime(mimeResult.getExpectedMime());
        result.setActualMime(mimeResult.getActualMime());
        result.setExtension(mimeResult.getExtension());
        result.setMessage(mimeResult.getMessage());

        // 5. Blocked MIME types check
        String[] blockedMimes = config.getBlockedMimes();
        List<String> blockedList = Arrays.asList(blockedMimes);
        if (mimeResult.getActualMime() != null && 
            blockedList.contains(mimeResult.getActualMime())) {
            result.setVerdict(SecurityResult.Verdict.CRITICAL);
            result.setMessage("File has blocked MIME type: " + mimeResult.getActualMime());
        }

        // 6. Auto-quarantine if dangerous
        if (config.isAutoQuarantine() && 
            (result.getVerdict() == SecurityResult.Verdict.CRITICAL || 
             result.getVerdict() == SecurityResult.Verdict.HIGH)) {
            try {
                quarantineFile(file, result);
                result.setQuarantined(true);
                result.setReason("Auto-quarantined due to security risk");
            } catch (IOException e) {
                logger.error("Error quarantining file", e);
                result.setMessage(result.getMessage() + " (Quarantine failed: " + e.getMessage() + ")");
            }
        }

        return result;
    }

    /**
     * Quarantine dangerous file
     */
    private void quarantineFile(File file, SecurityResult result) throws IOException {
        String quarantinePath = storageManager.getQuarantinePath();
        String sanitizedFilename = fileValidator.sanitizeFilename(file.getName());
        File quarantineFile = new File(quarantinePath, sanitizedFilename);
        
        // Add timestamp if file exists
        int counter = 1;
        while (quarantineFile.exists()) {
            String nameWithoutExt = FileUtil.getFileNameWithoutExtension(sanitizedFilename);
            String ext = FileUtil.getExtension(sanitizedFilename);
            quarantineFile = new File(quarantinePath, 
                    nameWithoutExt + "_" + counter + "." + ext);
            counter++;
        }

        FileUtil.moveFile(file, quarantineFile);
        logger.warn("File quarantined: {} -> {}", file.getName(), quarantineFile.getAbsolutePath());
    }

    /**
     * Check if file is safe
     */
    public boolean isSafe(File file) {
        SecurityResult result = checkFile(file);
        return result.isSafe();
    }
}

