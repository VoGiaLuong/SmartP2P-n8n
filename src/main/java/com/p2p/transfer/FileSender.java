package com.p2p.transfer;

import com.p2p.model.FileInfo;
import com.p2p.model.Peer;
import com.p2p.network.Packet;
import com.p2p.network.UDPClient;
import com.p2p.util.ChecksumUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * File sending logic with retry mechanism
 */
public class FileSender {
    private static final Logger logger = LogManager.getLogger(FileSender.class);
    private final FileChunker chunker;
    private final UDPClient udpClient;

    public FileSender() throws IOException {
        this.chunker = new FileChunker();
        this.udpClient = new UDPClient();
    }

    /**
     * Calculate total chunks for a file
     */
    public int calculateTotalChunks(long fileSize) {
        return chunker.calculateTotalChunks(fileSize);
    }

    /**
     * Send file to peer
     */
    public boolean sendFile(File file, Peer peer) throws IOException {
        return sendFile(file, peer, null);
    }

    /**
     * Send file to peer with progress tracking
     */
    public boolean sendFile(File file, Peer peer, com.p2p.model.OutgoingTransferSession session) throws IOException {
        logger.info("Starting file transfer: {} to {}", file.getName(), peer);

        // 1. Calculate SHA-256 checksum
        logger.info("Calculating checksum...");
        String checksum = ChecksumUtil.calculateChecksum(file);
        logger.info("Checksum: {}", checksum);

        // 2. Calculate total chunks
        int totalChunks = chunker.calculateTotalChunks(file.length());
        logger.info("File size: {} bytes, Total chunks: {}", file.length(), totalChunks);

        // 3. Create FileInfo
        FileInfo fileInfo = new FileInfo(file, checksum, totalChunks);
        String sessionId = UUID.randomUUID().toString();

        // 4. Send METADATA packet
        logger.info("Sending METADATA packet...");
        Packet metadataPacket = Packet.createMetadataPacket(sessionId, fileInfo);
        if (!udpClient.sendWithAck(metadataPacket, peer.getAddress(), peer.getPort(), 
                Packet.TYPE_METADATA_ACK)) {
            logger.error("Failed to send METADATA packet");
            return false;
        }
        logger.info("METADATA packet acknowledged");

        // 5. Split file into chunks
        logger.info("Splitting file into chunks...");
        List<byte[]> chunks = chunker.splitFile(file);

        // 6. Send DATA packets with retry
        logger.info("Sending {} chunks...", chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            Packet dataPacket = Packet.createDataPacket(sessionId, i, chunks.get(i));
            
            boolean sent = udpClient.sendWithAck(dataPacket, peer.getAddress(), peer.getPort(), 
                    Packet.TYPE_DATA_ACK);
            
            if (!sent) {
                logger.error("Failed to send chunk {} after retries", i);
                if (session != null) {
                    session.setStatus(com.p2p.model.OutgoingTransferSession.TransferStatus.FAILED);
                }
                return false;
            }

            // Update progress tracking
            if (session != null) {
                session.markChunkSent();
            }

            if ((i + 1) % 10 == 0 || i == chunks.size() - 1) {
                double progress = ((double) (i + 1) / chunks.size()) * 100;
                logger.info("Progress: {}% ({}/{})", String.format("%.2f", progress), i + 1, chunks.size());
            }
        }

        // 7. Send COMPLETE packet
        // Use longer timeout for COMPLETE packet as receiver needs time to merge chunks and verify checksum
        logger.info("Sending COMPLETE packet...");
        Packet completePacket = Packet.createCompletePacket(sessionId, checksum);
        // COMPLETE packet needs more time - receiver must merge chunks and verify checksum
        // Use 10 seconds timeout and 5 retries for this critical packet
        if (!udpClient.sendWithAck(completePacket, peer.getAddress(), peer.getPort(), 
                Packet.TYPE_COMPLETE_ACK, 5, 10000)) {
            logger.error("Failed to send COMPLETE packet after retries");
            return false;
        }

        logger.info("File transfer completed successfully: {}", file.getName());
        return true;
    }

    /**
     * Close resources
     */
    public void close() {
        if (udpClient != null) {
            udpClient.close();
        }
    }
}

