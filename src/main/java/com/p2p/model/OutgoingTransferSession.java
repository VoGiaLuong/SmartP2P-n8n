package com.p2p.model;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;


public class OutgoingTransferSession {
    private final String sessionId;
    private final File file;
    private final Peer peer;
    private final int totalChunks;
    private final AtomicInteger sentChunks;
    private final long startTime;
    private TransferStatus status;
    private String errorMessage;

    public enum TransferStatus {
        INITIALIZING,
        SENDING,
        COMPLETE,
        FAILED
    }

    public OutgoingTransferSession(String sessionId, File file, Peer peer, int totalChunks) {
        this.sessionId = sessionId;
        this.file = file;
        this.peer = peer;
        this.totalChunks = totalChunks;
        this.sentChunks = new AtomicInteger(0);
        this.startTime = System.currentTimeMillis();
        this.status = TransferStatus.INITIALIZING;
    }

    public void markChunkSent() {
        sentChunks.incrementAndGet();
        if (status == TransferStatus.INITIALIZING) {
            status = TransferStatus.SENDING;
        }
    }

    public double getProgress() {
        if (totalChunks == 0) {
            return 0.0;
        }
        return (double) sentChunks.get() / totalChunks * 100.0;
    }

    public int getSentChunks() {
        return sentChunks.get();
    }

    public int getTotalChunks() {
        return totalChunks;
    }

    public String getSessionId() {
        return sessionId;
    }

    public File getFile() {
        return file;
    }

    public Peer getPeer() {
        return peer;
    }

    public TransferStatus getStatus() {
        return status;
    }

    public void setStatus(TransferStatus status) {
        this.status = status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public long getStartTime() {
        return startTime;
    }

    public long getElapsedTime() {
        return System.currentTimeMillis() - startTime;
    }
}

