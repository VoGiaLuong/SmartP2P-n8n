package com.p2p.model;

import java.io.File;
import java.util.BitSet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages a file transfer session
 */
public class TransferSession {
    private String sessionId;
    private FileInfo fileInfo;
    private File tempDirectory;
    private BitSet receivedChunks;
    private AtomicInteger receivedChunkCount;
    private long startTime;
    private long lastActivity;
    private TransferStatus status;
    private String destinationPath;

    public enum TransferStatus {
        INITIALIZING,
        RECEIVING,
        MERGING,
        VERIFYING,
        COMPLETE,
        FAILED,
        CANCELLED
    }

    public TransferSession(String sessionId, FileInfo fileInfo, File tempDirectory) {
        this.sessionId = sessionId;
        this.fileInfo = fileInfo;
        this.tempDirectory = tempDirectory;
        this.receivedChunks = new BitSet(fileInfo.getTotalChunks());
        this.receivedChunkCount = new AtomicInteger(0);
        this.startTime = System.currentTimeMillis();
        this.lastActivity = System.currentTimeMillis();
        this.status = TransferStatus.INITIALIZING;
    }

    public void markChunkReceived(int chunkIndex) {
        if (!receivedChunks.get(chunkIndex)) {
            receivedChunks.set(chunkIndex);
            receivedChunkCount.incrementAndGet();
        }
        updateLastActivity();
    }

    public boolean isChunkReceived(int chunkIndex) {
        return receivedChunks.get(chunkIndex);
    }

    public boolean isComplete() {
        return receivedChunkCount.get() == fileInfo.getTotalChunks();
    }

    public double getProgress() {
        if (fileInfo.getTotalChunks() == 0) {
            return 0.0;
        }
        return (double) receivedChunkCount.get() / fileInfo.getTotalChunks() * 100.0;
    }

    public void updateLastActivity() {
        this.lastActivity = System.currentTimeMillis();
    }

    public long getElapsedTime() {
        return System.currentTimeMillis() - startTime;
    }

    public String getSessionId() {
        return sessionId;
    }

    public FileInfo getFileInfo() {
        return fileInfo;
    }

    public File getTempDirectory() {
        return tempDirectory;
    }

    public int getReceivedChunkCount() {
        return receivedChunkCount.get();
    }

    public TransferStatus getStatus() {
        return status;
    }

    public void setStatus(TransferStatus status) {
        this.status = status;
    }

    public String getDestinationPath() {
        return destinationPath;
    }

    public void setDestinationPath(String destinationPath) {
        this.destinationPath = destinationPath;
    }

    public long getLastActivity() {
        return lastActivity;
    }

    @Override
    public String toString() {
        return "TransferSession{" +
                "sessionId='" + sessionId + '\'' +
                ", fileName='" + fileInfo.getFileName() + '\'' +
                ", progress=" + String.format("%.2f", getProgress()) + "%" +
                ", status=" + status +
                ", receivedChunks=" + receivedChunkCount.get() + "/" + fileInfo.getTotalChunks() +
                '}';
    }
}

