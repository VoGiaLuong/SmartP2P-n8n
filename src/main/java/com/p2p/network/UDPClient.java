package com.p2p.network;

import com.p2p.config.AppConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.*;
import java.util.concurrent.CompletableFuture;

/**
 * UDP client for sending packets with retry mechanism
 */
public class UDPClient {
    private static final Logger logger = LogManager.getLogger(UDPClient.class);
    private final int maxRetries;
    private final long timeoutMs;
    private DatagramSocket socket;

    public UDPClient() throws SocketException {
        this.socket = new DatagramSocket();
        this.maxRetries = AppConfig.getInstance().getMaxRetries();
        this.timeoutMs = 2000; // 2 seconds default timeout
    }

    public UDPClient(int maxRetries, long timeoutMs) throws SocketException {
        this.socket = new DatagramSocket();
        this.maxRetries = maxRetries;
        this.timeoutMs = timeoutMs;
    }

    /**
     * Send packet and wait for ACK with retry
     */
    public boolean sendWithAck(Packet packet, InetAddress address, int port, byte expectedAckType) {
        return sendWithAck(packet, address, port, expectedAckType, maxRetries, timeoutMs);
    }

    /**
     * Send packet and wait for ACK with retry
     */
    public boolean sendWithAck(Packet packet, InetAddress address, int port, 
                               byte expectedAckType, int retries, long timeoutMs) {
        for (int attempt = 0; attempt <= retries; attempt++) {
            try {
                byte[] data = packet.serialize();
                DatagramPacket datagramPacket = new DatagramPacket(
                        data, data.length, address, port);

                // Send packet
                socket.send(datagramPacket);
                logger.debug("Sent {} packet to {}:{} (attempt {}/{})", 
                        packet.getTypeName(), address.getHostAddress(), port, 
                        attempt + 1, retries + 1);

                // Wait for ACK
                if (waitForAck(expectedAckType, packet.getSessionId(), timeoutMs)) {
                    logger.debug("Received ACK for {} packet", packet.getTypeName());
                    return true;
                }

                if (attempt < retries) {
                    long backoffMs = calculateBackoff(attempt);
                    logger.debug("No ACK received, retrying in {}ms...", backoffMs);
                    Thread.sleep(backoffMs);
                }
            } catch (IOException e) {
                logger.error("Error sending packet", e);
                if (attempt < retries) {
                    try {
                        Thread.sleep(calculateBackoff(attempt));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        logger.warn("Failed to receive ACK after {} attempts", retries + 1);
        return false;
    }

    /**
     * Send packet without waiting for ACK
     */
    public void send(Packet packet, InetAddress address, int port) throws IOException {
        byte[] data = packet.serialize();
        DatagramPacket datagramPacket = new DatagramPacket(
                data, data.length, address, port);
        socket.send(datagramPacket);
        logger.debug("Sent {} packet to {}:{}", 
                packet.getTypeName(), address.getHostAddress(), port);
    }

    /**
     * Send packet asynchronously
     */
    public CompletableFuture<Boolean> sendAsync(Packet packet, InetAddress address, 
                                                int port, byte expectedAckType) {
        return CompletableFuture.supplyAsync(() -> 
                sendWithAck(packet, address, port, expectedAckType));
    }

    /**
     * Wait for ACK packet
     * Note: This method may receive packets from other sources, but validates sessionId
     */
    private boolean waitForAck(byte expectedAckType, String sessionId, long timeoutMs) {
        try {
            socket.setSoTimeout((int) timeoutMs);
            byte[] buffer = new byte[65507];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);

            long startTime = System.currentTimeMillis();
            long endTime = startTime + timeoutMs;
            
            while (System.currentTimeMillis() < endTime) {
                try {
                    socket.receive(response);
                    Packet ackPacket = Packet.deserialize(response.getData());
                    if (ackPacket != null && 
                        ackPacket.getType() == expectedAckType &&
                        ackPacket.getSessionId().equals(sessionId)) {
                        return true;
                    }
                    // If packet doesn't match, continue waiting (might be from another transfer)
                } catch (SocketTimeoutException e) {
                    // Timeout, check if we should continue
                    if (System.currentTimeMillis() >= endTime) {
                        return false;
                    }
                    // Continue waiting
                }
            }
        } catch (IOException e) {
            logger.error("Error waiting for ACK", e);
        }
        return false;
    }

    /**
     * Calculate exponential backoff delay
     */
    private long calculateBackoff(int attempt) {
        return (long) Math.pow(2, attempt) * 100; // 100ms, 200ms, 400ms, ...
    }

    /**
     * Close the socket
     */
    public void close() {
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }

    /**
     * Get the local port
     */
    public int getLocalPort() {
        return socket != null ? socket.getLocalPort() : -1;
    }
}

