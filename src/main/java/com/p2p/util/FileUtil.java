package com.p2p.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * File operations utilities
 */
public class FileUtil {
    private static final Logger logger = LogManager.getLogger(FileUtil.class);

    /**
     * Create directory if it doesn't exist
     */
    public static void createDirectoryIfNotExists(String directoryPath) throws IOException {
        Path path = Paths.get(directoryPath);
        if (!Files.exists(path)) {
            Files.createDirectories(path);
            logger.debug("Created directory: {}", directoryPath);
        }
    }


    /**
     * Create directory if it doesn't exist
     */
    public static void createDirectoryIfNotExists(File directory) throws IOException {
        if (!directory.exists()) {
            directory.mkdirs();
            logger.debug("Created directory: {}", directory.getAbsolutePath());
        }
    }

    /**
     * Move file from source to destination
     */
    public static void moveFile(File source, File destination) throws IOException {
        createDirectoryIfNotExists(destination.getParentFile());
        Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
        logger.debug("Moved file from {} to {}", source.getAbsolutePath(), destination.getAbsolutePath());
    }

    /**
     * Copy file from source to destination
     */
    public static void copyFile(File source, File destination) throws IOException {
        createDirectoryIfNotExists(destination.getParentFile());
        Files.copy(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
        logger.debug("Copied file from {} to {}", source.getAbsolutePath(), destination.getAbsolutePath());
    }

    /**
     * Delete file or directory recursively
     */
    public static void deleteRecursively(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        if (file.delete()) {
            logger.debug("Deleted: {}", file.getAbsolutePath());
        } else {
            logger.warn("Failed to delete: {}", file.getAbsolutePath());
        }
    }

    /**
     * Get file extension from filename
     */
    public static String getExtension(String fileName) {
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot > 0 && lastDot < fileName.length() - 1) {
            return fileName.substring(lastDot + 1).toLowerCase();
        }
        return "";
    }

    /**
     * Get filename without extension
     */
    public static String getFileNameWithoutExtension(String fileName) {
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot > 0) {
            return fileName.substring(0, lastDot);
        }
        return fileName;
    }

    public static String addSuffixToFilename(String filename, String suffix) {
        if (filename == null) return null;
        int dot = filename.lastIndexOf('.');
        if (dot <= 0 || dot == filename.length() - 1) {
            // No extension
            return filename + suffix;
        }
        String name = filename.substring(0, dot);
        String ext = filename.substring(dot);
        return name + suffix + ext;
    }


    /**
     * Format file size in human-readable format
     */
    public static String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.2f KB", bytes / 1024.0);
        } else if (bytes < 1024 * 1024 * 1024) {
            return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
        } else {
            return String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
    }
}

