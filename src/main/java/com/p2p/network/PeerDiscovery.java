package com.p2p.network;
import java.util.stream.Collectors;


import com.p2p.config.AppConfig;
import com.p2p.model.Peer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.*;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * LAN peer discovery using UDP broadcast
 */
public class PeerDiscovery {
    private static final Logger logger = LogManager.getLogger(PeerDiscovery.class);
    private final int discoveryPort;
    private final int serverPort;
    private final Set<Peer> discoveredPeers;
    private final AtomicBoolean running;
    private DatagramSocket broadcastSocket;
    private ScheduledExecutorService scheduler;
    private PeerDiscoveryListener listener;
    private final long removeTimeoutMs;
    private final int cleanupIntervalSeconds;


    public interface PeerDiscoveryListener {
        void onPeerDiscovered(Peer peer);
    }

    public PeerDiscovery(int serverPort, PeerDiscoveryListener listener) {
        AppConfig config = AppConfig.getInstance();
        this.discoveryPort = config.getPeerDiscoveryPort();
        this.serverPort = serverPort;

        this.listener = listener;
        this.removeTimeoutMs = config.getPeerRemoveTimeoutMs();
        this.cleanupIntervalSeconds = config.getPeerCleanupIntervalSeconds();
        this.discoveredPeers = ConcurrentHashMap.newKeySet();
        this.running = new AtomicBoolean(false);
    }

    /**
     * Start peer discovery
     */
    public void start() throws IOException {
        if (running.get()) {
            logger.warn("Peer discovery is already running");
            return;
        }

        if (!AppConfig.getInstance().isPeerDiscoveryEnabled()) {
            logger.info("Peer discovery is disabled in configuration");
            return;
        }

        // Bind socket to discovery port to listen for broadcasts
        broadcastSocket = new DatagramSocket(discoveryPort);
        broadcastSocket.setBroadcast(true);
        running.set(true);

        scheduler = Executors.newScheduledThreadPool(2);

        // Start broadcasting
        scheduler.scheduleAtFixedRate(this::broadcastPresence, 0, 5, TimeUnit.SECONDS);

        // Start listening for broadcasts
        scheduler.submit(this::listenForBroadcasts);

        scheduler.scheduleAtFixedRate(
                this::cleanupStalePeers,
                cleanupIntervalSeconds,
                cleanupIntervalSeconds,
                TimeUnit.SECONDS
        );

        // Remove peers that stop broadcasting (offline)

        logger.info("Peer discovery started on port {}", discoveryPort);
    }

    /**
     * Broadcast presence to LAN
     */
    private void broadcastPresence() {
        try {
            String peerInfo = InetAddress.getLocalHost().getHostAddress() + ":" + serverPort;
            Packet discoveryPacket = Packet.createDiscoveryPacket(peerInfo);
            byte[] data = discoveryPacket.serialize();

            // Broadcast to all interfaces
            for (NetworkInterface networkInterface :
                    java.util.Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (networkInterface.isLoopback() || !networkInterface.isUp()) {
                    continue;
                }

                for (InterfaceAddress address : networkInterface.getInterfaceAddresses()) {
                    InetAddress broadcast = address.getBroadcast();
                    if (broadcast != null) {
                        try {
                            DatagramPacket packet = new DatagramPacket(
                                    data, data.length, broadcast, discoveryPort);
                            broadcastSocket.send(packet);
                            logger.debug("Broadcasted presence to {}", broadcast.getHostAddress());
                        } catch (IOException e) {
                            logger.debug("Failed to broadcast to {}", broadcast.getHostAddress());
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Error broadcasting presence", e);
        }
    }


    private void cleanupStalePeers() {
        long now = System.currentTimeMillis();

        for (Peer p : discoveredPeers) {
            long delta = now - p.getLastSeen();
            if (delta > removeTimeoutMs) {
                if (discoveredPeers.remove(p)) {
                    logger.info("Removed stale peer ({} ms since last seen): {}", delta, p);
                }
            }
        }
    }


    /**
     * Listen for discovery broadcasts
     */
    private void listenForBroadcasts() {
        byte[] buffer = new byte[1024];

        while (running.get()) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                broadcastSocket.receive(packet);

                Packet discoveryPacket = Packet.deserialize(packet.getData());
                if (discoveryPacket != null &&
                        discoveryPacket.getType() == Packet.TYPE_DISCOVERY) {
                    handleDiscoveryPacket(discoveryPacket, packet.getAddress());
                }
            } catch (IOException e) {
                if (running.get()) {
                    logger.error("Error listening for broadcasts", e);
                }
            }
        }
    }

    /**
     * Handle received discovery packet
     */
    private void handleDiscoveryPacket(Packet packet, InetAddress senderAddress) {
        try {
            String peerInfo = new String(packet.getPayload(), java.nio.charset.StandardCharsets.UTF_8);
            String[] parts = peerInfo.split(":");
            if (parts.length == 2) {
                int port = Integer.parseInt(parts[1]);

                // Don't add ourselves
                if (port == serverPort) {
                    return;
                }

                Peer peer = new Peer(senderAddress, port);
                if (discoveredPeers.add(peer)) {
                    logger.info("Discovered new peer: {}", peer);
                    if (listener != null) {
                        listener.onPeerDiscovered(peer);
                    }
                } else {
                    // Update last seen
                    discoveredPeers.stream()
                            .filter(p -> p.equals(peer))
                            .findFirst()
                            .ifPresent(Peer::updateLastSeen);
                }
            }
        } catch (Exception e) {
            logger.error("Error handling discovery packet", e);
        }
    }

    /**
     * Stop peer discovery
     */
    public void stop() {
        running.set(false);
        if (broadcastSocket != null && !broadcastSocket.isClosed()) {
            broadcastSocket.close();
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        logger.info("Peer discovery stopped");
    }

    /**
     * Get discovered peers
     */
    public Set<Peer> getDiscoveredPeers() {
        return discoveredPeers;
    }

    /**
     * Manually add a peer
     */
    public void addPeer(Peer peer) {
        if (discoveredPeers.add(peer)) {
            logger.info("Manually added peer: {}", peer);
            if (listener != null) {
                listener.onPeerDiscovered(peer);
            }
        }
    }

    /**
     * Remove a peer
     */
    public void removePeer(Peer peer) {
        if (discoveredPeers.remove(peer)) {
            logger.info("Removed peer: {}", peer);
        }
    }
}

