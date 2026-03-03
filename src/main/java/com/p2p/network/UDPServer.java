package com.p2p.network;

import com.p2p.config.AppConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Multi-threaded UDP server for receiving packets
 */
public class UDPServer {
    private static final Logger logger = LogManager.getLogger(UDPServer.class);
    private final int port;
    private final ExecutorService threadPool;
    private DatagramSocket socket;
    private AtomicBoolean running;
    private PacketHandler packetHandler;

    public interface PacketHandler {
        void handlePacket(Packet packet, String senderAddress, int senderPort);
    }

    public UDPServer(int port, PacketHandler packetHandler) {
        this.port = port;
        this.packetHandler = packetHandler;
        this.threadPool = Executors.newFixedThreadPool(10);
        this.running = new AtomicBoolean(false);
    }

    public UDPServer(PacketHandler packetHandler) {
        this(AppConfig.getInstance().getUdpServerPort(), packetHandler);
    }

    /**
     * Start the UDP server
     */
    public void start() throws SocketException {
        if (running.get()) {
            logger.warn("UDP server is already running");
            return;
        }

        socket = new DatagramSocket(port);
        running.set(true);
        logger.info("UDP server started on port {}", port);

        // Start listener thread
        Thread listenerThread = new Thread(this::listen, "UDP-Server-Listener");
        listenerThread.setDaemon(true);
        listenerThread.start();
    }

    /**
     * Listen for incoming packets
     */
    private void listen() {
        byte[] buffer = new byte[65507]; // Max UDP packet size

        while (running.get()) {
            try {
                DatagramPacket datagramPacket = new DatagramPacket(buffer, buffer.length);
                socket.receive(datagramPacket);

                // Process packet in thread pool
                threadPool.submit(() -> {
                    try {
                        Packet packet = Packet.deserialize(datagramPacket.getData());
                        if (packet != null) {
                            String senderAddress = datagramPacket.getAddress().getHostAddress();
                            int senderPort = datagramPacket.getPort();
                            logger.debug("Received {} packet from {}:{}", 
                                    packet.getTypeName(), senderAddress, senderPort);
                            packetHandler.handlePacket(packet, senderAddress, senderPort);
                        } else {
                            logger.warn("Failed to deserialize packet from {}:{}", 
                                    datagramPacket.getAddress().getHostAddress(), 
                                    datagramPacket.getPort());
                        }
                    } catch (Exception e) {
                        logger.error("Error handling packet", e);
                    }
                });
            } catch (IOException e) {
                if (running.get()) {
                    logger.error("Error receiving packet", e);
                }
            }
        }
    }

    /**
     * Stop the UDP server
     */
    public void stop() {
        running.set(false);
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
        threadPool.shutdown();
        logger.info("UDP server stopped");
    }

    /**
     * Get the port the server is listening on
     */
    public int getPort() {
        return port;
    }

    /**
     * Check if server is running
     */
    public boolean isRunning() {
        return running.get();
    }

    /**
     * Get the socket (for sending responses)
     */
    public DatagramSocket getSocket() {
        return socket;
    }
}

