package com.p2p.transfer;

import com.p2p.model.Peer;
import com.p2p.model.TransferSession;
import com.p2p.network.Packet;
import com.p2p.network.UDPServer;
import com.p2p.storage.FileOrganizer;
import com.p2p.storage.StorageManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Transfer orchestration manager
 */
public class TransferManager {
    private static final Logger logger = LogManager.getLogger(TransferManager.class);
    private final FileSender fileSender;
    private final FileReceiver fileReceiver;
    private final ConcurrentMap<String, TransferSession> activeSessions; // Incoming transfers
    private final ConcurrentMap<String, com.p2p.model.OutgoingTransferSession> outgoingSessions; // Outgoing transfers
    // Used indirectly via setFileOrganizer() and passed to FileReceiver
    private FileOrganizer fileOrganizer;
    // Used indirectly via initialize() and passed to FileReceiver
    private UDPServer udpServer;

    public TransferManager(StorageManager storageManager) throws IOException {
        this.fileSender = new FileSender();
        this.fileReceiver = new FileReceiver(storageManager);
        this.activeSessions = new ConcurrentHashMap<>();
        this.outgoingSessions = new ConcurrentHashMap<>();
    }

    /**
     * Initialize with UDP server
     */
    public void initialize(UDPServer server) {
        this.udpServer = server;
        this.fileReceiver.start(server);
    }

    /**
     * Set file organizer for processing completed transfers
     */
    public void setFileOrganizer(FileOrganizer fileOrganizer) {
        this.fileOrganizer = fileOrganizer;
        this.fileReceiver.setFileOrganizer(fileOrganizer);
    }

    /**
     * Handle packet from UDP server
     */
    public void handlePacket(Packet packet, String senderAddress, int senderPort) {
        try {
            InetAddress address = InetAddress.getByName(senderAddress);
            handleIncomingPacket(packet, address, senderPort);
        } catch (Exception e) {
            logger.error("Error handling incoming packet", e);
        }
    }

    /**
     * Handle incoming packet
     */
    private void handleIncomingPacket(Packet packet, InetAddress senderAddress, int senderPort) {
        byte type = packet.getType();
        String sessionId = packet.getSessionId();

        switch (type) {
            case Packet.TYPE_METADATA:
                TransferSession session = fileReceiver.handleMetadata(packet, senderAddress, senderPort);
                if (session != null) {
                    activeSessions.put(sessionId, session);
                }
                break;

            case Packet.TYPE_DATA:
                fileReceiver.handleData(packet, senderAddress, senderPort);
                break;

            case Packet.TYPE_COMPLETE:
                TransferSession completeSession = fileReceiver.getSession(sessionId);
                if (completeSession != null) {
                    fileReceiver.handleComplete(completeSession, senderAddress, senderPort);
                    // Notify that transfer is complete for processing
                    if (completeSession.getStatus() == TransferSession.TransferStatus.COMPLETE) {
                        // File will be processed by FileOrganizer via FileReceiver
                    }
                }
                break;

            case Packet.TYPE_ERROR:
                logger.error("Received ERROR packet: {}", packet.extractErrorMessage());
                TransferSession errorSession = activeSessions.get(sessionId);
                if (errorSession != null) {
                    errorSession.setStatus(TransferSession.TransferStatus.FAILED);
                }
                break;

            default:
                logger.debug("Unhandled packet type: {}", packet.getTypeName());
        }
    }

    /**
     * Send file to peer
     */
    public CompletableFuture<Boolean> sendFile(File file, Peer peer) {
        return CompletableFuture.supplyAsync(() -> {
            String sessionId = java.util.UUID.randomUUID().toString();
            int totalChunks = fileSender.calculateTotalChunks(file.length());
            com.p2p.model.OutgoingTransferSession outgoingSession = 
                new com.p2p.model.OutgoingTransferSession(sessionId, file, peer, totalChunks);
            outgoingSessions.put(sessionId, outgoingSession);
            
            try {
                logger.info("Starting file transfer: {} to {}", file.getName(), peer);
                boolean success = fileSender.sendFile(file, peer, outgoingSession);
                if (success) {
                    outgoingSession.setStatus(com.p2p.model.OutgoingTransferSession.TransferStatus.COMPLETE);
                    logger.info("File transfer completed successfully: {}", file.getName());
                } else {
                    outgoingSession.setStatus(com.p2p.model.OutgoingTransferSession.TransferStatus.FAILED);
                    logger.error("File transfer failed: {}", file.getName());
                }
                return success;
            } catch (Exception e) {
                outgoingSession.setStatus(com.p2p.model.OutgoingTransferSession.TransferStatus.FAILED);
                outgoingSession.setErrorMessage(e.getMessage());
                logger.error("Error sending file", e);
                return false;
            }
        });
    }

    /**
     * Get all outgoing transfer sessions
     */
    public ConcurrentMap<String, com.p2p.model.OutgoingTransferSession> getOutgoingSessions() {
        return outgoingSessions;
    }

    /**
     * Cleanup completed outgoing sessions
     */
    public void cleanupCompletedOutgoingSessions() {
        outgoingSessions.entrySet().removeIf(entry -> {
            com.p2p.model.OutgoingTransferSession session = entry.getValue();
            boolean shouldRemove = session.getStatus() == com.p2p.model.OutgoingTransferSession.TransferStatus.COMPLETE ||
                    session.getStatus() == com.p2p.model.OutgoingTransferSession.TransferStatus.FAILED;
            if (shouldRemove) {
                logger.debug("Removed completed outgoing session: {}", entry.getKey());
            }
            return shouldRemove;
        });
    }

    /**
     * Get active transfer session
     */
    public TransferSession getSession(String sessionId) {
        return activeSessions.get(sessionId);
    }

    /**
     * Get all active sessions
     */
    public ConcurrentMap<String, TransferSession> getActiveSessions() {
        return activeSessions;
    }

    /**
     * Cleanup completed sessions
     */
    public void cleanupCompletedSessions() {
        activeSessions.entrySet().removeIf(entry -> {
            TransferSession session = entry.getValue();
            boolean shouldRemove = session.getStatus() == TransferSession.TransferStatus.COMPLETE ||
                    session.getStatus() == TransferSession.TransferStatus.FAILED ||
                    session.getStatus() == TransferSession.TransferStatus.CANCELLED;
            if (shouldRemove) {
                fileReceiver.removeSession(entry.getKey());
                logger.debug("Removed completed session: {}", entry.getKey());
            }
            return shouldRemove;
        });
    }

    /**
     * Cancel transfer
     */
    public void cancelTransfer(String sessionId) {
        TransferSession session = activeSessions.get(sessionId);
        if (session != null) {
            session.setStatus(TransferSession.TransferStatus.CANCELLED);
            fileReceiver.removeSession(sessionId);
            activeSessions.remove(sessionId);
            logger.info("Cancelled transfer: {}", sessionId);
        }
    }

    /**
     * Shutdown
     */
    public void shutdown() {
        fileSender.close();
        logger.info("Transfer manager shut down");
    }
}

