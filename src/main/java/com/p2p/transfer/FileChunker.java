package com.p2p.transfer;

import com.p2p.config.AppConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * File chunking utility - splits files into chunks and merges them back
 */
public class FileChunker {
    private static final Logger logger = LogManager.getLogger(FileChunker.class);
    private final int chunkSize;

    public FileChunker() {
        this.chunkSize = AppConfig.getInstance().getChunkSize();
    }

    public FileChunker(int chunkSize) {
        this.chunkSize = chunkSize;
    }

    /**
     * Split file into chunks
     */
    public List<byte[]> splitFile(File file) throws IOException {
        List<byte[]> chunks = new ArrayList<>();
        
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buffer = new byte[chunkSize];
            int bytesRead;
            
            while ((bytesRead = fis.read(buffer)) != -1) {
                if (bytesRead < chunkSize) {
                    // Last chunk might be smaller
                    byte[] lastChunk = new byte[bytesRead];
                    System.arraycopy(buffer, 0, lastChunk, 0, bytesRead);
                    chunks.add(lastChunk);
                } else {
                    chunks.add(buffer.clone());
                }
            }
        }
        
        logger.debug("Split file {} into {} chunks", file.getName(), chunks.size());
        return chunks;
    }

    /**
     * Save chunk to file
     */
    public void saveChunk(byte[] chunkData, String chunkFilePath) throws IOException {
        Path chunkPath = Paths.get(chunkFilePath);
        Files.createDirectories(chunkPath.getParent());
        Files.write(chunkPath, chunkData);
    }

    /**
     * Merge chunks back into a file
     */
    public void mergeChunks(String tempDirectory, String outputFilePath, int totalChunks) throws IOException {
        File outputFile = new File(outputFilePath);
        Files.createDirectories(outputFile.getParentFile().toPath());

        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
            for (int i = 0; i < totalChunks; i++) {
                String chunkPath = tempDirectory + File.separator + String.format("chunk_%06d.dat", i);
                File chunkFile = new File(chunkPath);
                
                if (!chunkFile.exists()) {
                    throw new IOException("Missing chunk: " + chunkPath);
                }

                try (FileInputStream fis = new FileInputStream(chunkFile)) {
                    byte[] buffer = new byte[chunkSize];
                    int bytesRead;
                    while ((bytesRead = fis.read(buffer)) != -1) {
                        fos.write(buffer, 0, bytesRead);
                    }
                }
            }
        }

        logger.debug("Merged {} chunks into {}", totalChunks, outputFilePath);
    }

    /**
     * Verify all chunks exist
     */
    public boolean verifyChunksComplete(String tempDirectory, int totalChunks) {
        for (int i = 0; i < totalChunks; i++) {
            String chunkPath = tempDirectory + File.separator + String.format("chunk_%06d.dat", i);
            File chunkFile = new File(chunkPath);
            if (!chunkFile.exists()) {
                logger.warn("Missing chunk: {}", chunkPath);
                return false;
            }
        }
        return true;
    }

    /**
     * Get missing chunk indices
     */
    public List<Integer> getMissingChunks(String tempDirectory, int totalChunks) {
        List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < totalChunks; i++) {
            String chunkPath = tempDirectory + File.separator + String.format("chunk_%06d.dat", i);
            File chunkFile = new File(chunkPath);
            if (!chunkFile.exists()) {
                missing.add(i);
            }
        }
        return missing;
    }

    /**
     * Calculate total chunks needed for a file
     */
    public int calculateTotalChunks(long fileSize) {
        return (int) Math.ceil((double) fileSize / chunkSize);
    }

    /**
     * Get chunk size
     */
    public int getChunkSize() {
        return chunkSize;
    }

    /**
     * Read chunk from file
     */
    public byte[] readChunk(String chunkFilePath) throws IOException {
        return Files.readAllBytes(Paths.get(chunkFilePath));
    }

    /**
     * Clean up chunk directory
     */
    public void cleanupChunks(String tempDirectory) {
        File dir = new File(tempDirectory);
        if (dir.exists() && dir.isDirectory()) {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.delete()) {
                        logger.debug("Deleted chunk file: {}", file.getName());
                    }
                }
            }
            if (dir.delete()) {
                logger.debug("Deleted chunk directory: {}", tempDirectory);
            }
        }
    }
}

