package com.p2p.transfer;

import com.p2p.model.FileInfo;
import com.p2p.model.TransferSession;
import com.p2p.network.Packet;
import com.p2p.network.UDPServer;
import com.p2p.storage.FileOrganizer;
import com.p2p.storage.StorageManager;
import com.p2p.util.ChecksumUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * File receiving logic with session management
 */
public class FileReceiver {
    private static final Logger logger = LogManager.getLogger(FileReceiver.class);
    private final FileChunker chunker;
    private final ConcurrentMap<String, TransferSession> sessions;
    private final StorageManager storageManager;
    private FileOrganizer fileOrganizer;
    private UDPServer udpServer;

    public FileReceiver(StorageManager storageManager) {
        this.chunker = new FileChunker();
        this.sessions = new ConcurrentHashMap<>();
        this.storageManager = storageManager;
    }

    /**
     * Start receiving files
     */
    public void start(UDPServer server) {
        this.udpServer = server;
        logger.info("File receiver started");
    }

    /**
     * Set file organizer for processing completed transfers
     */
    public void setFileOrganizer(FileOrganizer fileOrganizer) {
        this.fileOrganizer = fileOrganizer;
    }

    /**
     * Handle METADATA packet - create transfer session
     */
    public TransferSession handleMetadata(Packet packet, InetAddress senderAddress, int senderPort) {
        FileInfo fileInfo = packet.extractFileInfo();
        if (fileInfo == null) {
            logger.error("Failed to extract FileInfo from METADATA packet");
            return null;
        }

        String sessionId = packet.getSessionId();
        logger.info("Received METADATA for file: {} (session: {})", fileInfo.getFileName(), sessionId);

        // Create temp directory for chunks
        String tempDirPath = storageManager.getTempPath() + File.separator + sessionId;
        File tempDir = new File(tempDirPath);
        tempDir.mkdirs();

        // Create transfer session
        TransferSession session = new TransferSession(sessionId, fileInfo, tempDir);
        session.setStatus(TransferSession.TransferStatus.RECEIVING);
        sessions.put(sessionId, session);

        // Send METADATA_ACK
        sendAck(Packet.createMetadataAck(sessionId), senderAddress, senderPort);

        logger.info("Created transfer session: {}", session);
        return session;
    }

    /**
     * Handle DATA packet - save chunk
     */
    public void handleData(Packet packet, InetAddress senderAddress, int senderPort) {
        String sessionId = packet.getSessionId();
        int chunkIndex = packet.getChunkIndex();
        byte[] chunkData = packet.getPayload();

        TransferSession session = sessions.get(sessionId);
        if (session == null) {
            logger.warn("Received DATA packet for unknown session: {}", sessionId);
            return;
        }

        try {
            // Save chunk
            String chunkPath = session.getTempDirectory().getAbsolutePath() + 
                    File.separator + String.format("chunk_%06d.dat", chunkIndex);
            chunker.saveChunk(chunkData, chunkPath);

            // Mark chunk as received
            session.markChunkReceived(chunkIndex);
            session.updateLastActivity();

            // Send DATA_ACK
            sendAck(Packet.createDataAck(sessionId, chunkIndex), senderAddress, senderPort);

            // Log progress
            if (chunkIndex % 10 == 0 || session.isComplete()) {
                logger.info("Session {}: {}% complete ({}/{})", 
                        sessionId, String.format("%.2f", session.getProgress()), 
                        session.getReceivedChunkCount(), 
                        session.getFileInfo().getTotalChunks());
            }

            // Check if complete
            if (session.isComplete()) {
                handleComplete(session, senderAddress, senderPort);
            }
        } catch (IOException e) {
            logger.error("Error handling DATA packet for session: {}", sessionId, e);
        }
    }

    /**
     * Handle COMPLETE packet - merge chunks and verify
     * Synchronized to prevent race conditions
     */
    public synchronized void handleComplete(TransferSession session, InetAddress senderAddress, int senderPort) {
        if (session.getStatus() == TransferSession.TransferStatus.COMPLETE ||
            session.getStatus() == TransferSession.TransferStatus.MERGING ||
            session.getStatus() == TransferSession.TransferStatus.VERIFYING) {
            return; // Already processing
        }

        session.setStatus(TransferSession.TransferStatus.MERGING);
        logger.info("All chunks received for session: {}, merging...", session.getSessionId());

        try {
            // Verify all chunks exist
            if (!chunker.verifyChunksComplete(
                    session.getTempDirectory().getAbsolutePath(), 
                    session.getFileInfo().getTotalChunks())) {
                logger.error("Missing chunks for session: {}", session.getSessionId());
                session.setStatus(TransferSession.TransferStatus.FAILED);
                return;
            }

            // Merge chunks
            String outputPath = storageManager.getIncomingPath() + File.separator + 
                    session.getFileInfo().getFileName();
            chunker.mergeChunks(
                    session.getTempDirectory().getAbsolutePath(),
                    outputPath,
                    session.getFileInfo().getTotalChunks());

            // Verify checksum
            session.setStatus(TransferSession.TransferStatus.VERIFYING);
            File mergedFile = new File(outputPath);
            String actualChecksum = ChecksumUtil.calculateChecksum(mergedFile);
            String expectedChecksum = session.getFileInfo().getChecksum();

            if (!actualChecksum.equalsIgnoreCase(expectedChecksum)) {
                logger.error("Checksum mismatch for session: {}. Expected: {}, Actual: {}", 
                        session.getSessionId(), expectedChecksum, actualChecksum);
                session.setStatus(TransferSession.TransferStatus.FAILED);
                mergedFile.delete();
                return;
            }

            logger.info("Checksum verified for session: {}", session.getSessionId());
            session.setDestinationPath(outputPath);
            session.setStatus(TransferSession.TransferStatus.COMPLETE);

            // Send COMPLETE_ACK immediately after verification (before processing)
            // This ensures sender gets confirmation quickly
            sendAck(Packet.createCompleteAck(session.getSessionId()), senderAddress, senderPort);
            logger.debug("Sent COMPLETE_ACK for session: {}", session.getSessionId());

            // Cleanup temp directory
            chunker.cleanupChunks(session.getTempDirectory().getAbsolutePath());

            logger.info("File transfer completed: {}", outputPath);

            // Process file (security check, organize, N8n webhook) - do this after sending ACK
            // This way sender doesn't have to wait for file processing
            if (fileOrganizer != null) {
                fileOrganizer.processReceivedFile(session);
            }
        } catch (IOException e) {
            logger.error("Error completing transfer for session: {}", session.getSessionId(), e);
            session.setStatus(TransferSession.TransferStatus.FAILED);
        }
    }

    /**
     * Send ACK packet
     */
    private void sendAck(Packet ackPacket, InetAddress address, int port) {
        try {
            if (udpServer != null && udpServer.getSocket() != null) {
                byte[] data = ackPacket.serialize();
                java.net.DatagramPacket datagramPacket = new java.net.DatagramPacket(
                        data, data.length, address, port);
                udpServer.getSocket().send(datagramPacket);
            }
        } catch (IOException e) {
            logger.error("Error sending ACK", e);
        }
    }

    /**
     * Get transfer session
     */
    public TransferSession getSession(String sessionId) {
        return sessions.get(sessionId);
    }

    /**
     * Remove completed session
     */
    public void removeSession(String sessionId) {
        sessions.remove(sessionId);
    }

    /**
     * Get all active sessions
     */
    public ConcurrentMap<String, TransferSession> getSessions() {
        return sessions;
    }
}

