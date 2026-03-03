package com.p2p.storage;

import com.p2p.config.AppConfig;
import com.p2p.util.FileUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;

/**
 * Storage directory management
 */
public class StorageManager {
    private static final Logger logger = LogManager.getLogger(StorageManager.class);
    private final String basePath;
    private final String incomingPath;
    private final String organizedPath;
    private final String quarantinePath;
    private final String tempPath;
    private final String organizedAiPath;


    public StorageManager() throws IOException {
        AppConfig config = AppConfig.getInstance();
        this.basePath = config.getStorageBasePath();
        this.incomingPath = config.getStorageIncomingPath();
        this.organizedPath = config.getStorageOrganizedPath();
        this.quarantinePath = config.getStorageQuarantinePath();
        this.tempPath = config.getStorageTempPath();
        this.organizedAiPath = this.organizedPath + File.separator + "ai";
        initializeDirectories();
    }

    /**
     * Initialize all storage directories
     */
    private void initializeDirectories() throws IOException {
        FileUtil.createDirectoryIfNotExists(basePath);
        FileUtil.createDirectoryIfNotExists(incomingPath);
        FileUtil.createDirectoryIfNotExists(organizedPath);
        FileUtil.createDirectoryIfNotExists(quarantinePath);
        FileUtil.createDirectoryIfNotExists(tempPath);
        FileUtil.createDirectoryIfNotExists(organizedAiPath);
        // Create organized subdirectories
        createOrganizedSubdirectories();

        logger.info("Storage directories initialized");
        logger.info("Base: {}", basePath);
        logger.info("Incoming: {}", incomingPath);
        logger.info("Organized: {}", organizedPath);
        logger.info("Quarantine: {}", quarantinePath);
        logger.info("Temp: {}", tempPath);
    }

    /**
     * Create organized subdirectories
     */
    private void createOrganizedSubdirectories() throws IOException {
        String[] subdirs = {
            "documents",
            "images",
            "videos",
            "audio",
            "archives",
            "code",
            "others"
        };

        for (String subdir : subdirs) {
            FileUtil.createDirectoryIfNotExists(organizedPath + File.separator + subdir);
        }
    }

    /**
     * Get incoming path
     */
    public String getIncomingPath() {
        return incomingPath;
    }

    /**
     * Get organized path
     */
    public String getOrganizedPath() {
        return organizedPath;
    }

    /**
     * Get quarantine path
     */
    public String getQuarantinePath() {
        return quarantinePath;
    }

    /**
     * Get temp path
     */
    public String getTempPath() {
        return tempPath;
    }

    /**
     * Get base path
     */
    public String getBasePath() {
        return basePath;
    }

    /**
     * Get organized subdirectory for file type
     */
    public String getOrganizedSubdirectory(String extension) {
        if (extension == null || extension.isEmpty()) {
            return organizedPath + File.separator + "others";
        }

        String ext = extension.toLowerCase();
        switch (ext) {
            case "pdf":
            case "doc":
            case "docx":
            case "xls":
            case "xlsx":
            case "txt":
            case "rtf":
                return organizedPath + File.separator + "documents";

            case "jpg":
            case "jpeg":
            case "png":
            case "gif":
            case "bmp":
            case "svg":
            case "webp":
                return organizedPath + File.separator + "images";

            case "mp4":
            case "avi":
            case "mov":
            case "wmv":
            case "flv":
            case "mkv":
                return organizedPath + File.separator + "videos";

            case "mp3":
            case "wav":
            case "flac":
            case "aac":
            case "ogg":
                return organizedPath + File.separator + "audio";

            case "zip":
            case "rar":
            case "7z":
            case "tar":
            case "gz":
                return organizedPath + File.separator + "archives";

            case "java":
            case "py":
            case "js":
            case "cpp":
            case "c":
            case "h":
            case "xml":
            case "json":
            case "html":
            case "css":
                return organizedPath + File.separator + "code";

            default:
                return organizedPath + File.separator + "others";
        }
    }

    /**
     * Cleanup old temp files
     */
    public void cleanupTempFiles(long olderThanMs) {
        File tempDir = new File(tempPath);
        if (!tempDir.exists() || !tempDir.isDirectory()) {
            return;
        }

        File[] files = tempDir.listFiles();
        if (files == null) {
            return;
        }

        long currentTime = System.currentTimeMillis();
        int cleaned = 0;

        for (File file : files) {
            if (file.isDirectory()) {
                // Check if session directory is old
                if (currentTime - file.lastModified() > olderThanMs) {
                    FileUtil.deleteRecursively(file);
                    cleaned++;
                }
            } else {
                // Check if temp file is old
                if (currentTime - file.lastModified() > olderThanMs) {
                    file.delete();
                    cleaned++;
                }
            }
        }

        if (cleaned > 0) {
            logger.info("Cleaned up {} old temp files/directories", cleaned);
        }
    }

    public String getOrganizedAiPath() {
        return organizedAiPath;
    }

    public String getAiLabelDirectory(String label) throws IOException {
        String safe = sanitizeLabel(label);
        String dir = organizedAiPath + File.separator + safe;
        FileUtil.createDirectoryIfNotExists(dir);
        return dir;
    }

    private String sanitizeLabel(String label) {
        if (label == null) return "unknown";
        String s = label.trim();
        if (s.isEmpty()) return "unknown";
        // replace unsafe chars for folder name
        s = s.replaceAll("[\\\\/:*?\"<>|]", "_");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() > 50) s = s.substring(0, 50).trim();
        return s.isEmpty() ? "unknown" : s;
    }

}

