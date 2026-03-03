package com.p2p.model;

import java.io.File;

/**
 * File metadata information
 */
public class FileInfo {
    private String fileName;
    private long fileSize;
    private String checksum;
    private int totalChunks;
    private String mimeType;
    private String extension;

    public FileInfo() {
    }

    public FileInfo(File file, String checksum, int totalChunks) {
        this.fileName = file.getName();
        this.fileSize = file.length();
        this.checksum = checksum;
        this.totalChunks = totalChunks;
        this.extension = getExtensionFromFileName(fileName);
    }

    private String getExtensionFromFileName(String fileName) {
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot > 0 && lastDot < fileName.length() - 1) {
            return fileName.substring(lastDot + 1).toLowerCase();
        }
        return "";
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
        this.extension = getExtensionFromFileName(fileName);
    }

    public long getFileSize() {
        return fileSize;
    }

    public void setFileSize(long fileSize) {
        this.fileSize = fileSize;
    }

    public String getChecksum() {
        return checksum;
    }

    public void setChecksum(String checksum) {
        this.checksum = checksum;
    }

    public int getTotalChunks() {
        return totalChunks;
    }

    public void setTotalChunks(int totalChunks) {
        this.totalChunks = totalChunks;
    }

    public String getMimeType() {
        return mimeType;
    }

    public void setMimeType(String mimeType) {
        this.mimeType = mimeType;
    }

    public String getExtension() {
        return extension;
    }

    public void setExtension(String extension) {
        this.extension = extension;
    }

    @Override
    public String toString() {
        return "FileInfo{" +
                "fileName='" + fileName + '\'' +
                ", fileSize=" + fileSize +
                ", checksum='" + checksum + '\'' +
                ", totalChunks=" + totalChunks +
                ", mimeType='" + mimeType + '\'' +
                ", extension='" + extension + '\'' +
                '}';
    }
}

