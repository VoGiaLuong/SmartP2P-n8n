package com.p2p.service;

import com.p2p.config.AppConfig;
import com.p2p.model.Peer;
import com.p2p.model.TransferSession;
import com.p2p.network.PeerDiscovery;
import com.p2p.network.UDPServer;
import com.p2p.storage.FileOrganizer;
import com.p2p.storage.StorageManager;
import com.p2p.transfer.TransferManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Service layer for P2P File Sharing System
 * Contains business logic separated from UI
 */
public class P2PService {
    private static final Logger logger = LogManager.getLogger(P2PService.class);

    private static final int CLEANUP_INITIAL_DELAY_HOURS = 1;
    private static final int CLEANUP_PERIOD_HOURS = 1;
    private static final long TEMP_FILE_MAX_AGE_HOURS = 1;

    private final AppConfig config;
    private final StorageManager storageManager;
    private final TransferManager transferManager;
    private final FileOrganizer fileOrganizer;
    private final UDPServer udpServer;
    private final PeerDiscovery peerDiscovery;
    private final Set<Peer> knownPeers;
    private ScheduledExecutorService scheduler;
    private boolean initialized = false;

    public P2PService() throws IOException {
        this.config = AppConfig.getInstance();
        this.storageManager = new StorageManager();
        this.transferManager = new TransferManager(storageManager);
        this.fileOrganizer = new FileOrganizer(storageManager);
        this.knownPeers = ConcurrentHashMap.newKeySet();

        // Initialize UDP server
        int      serverPort = config.getUdpServerPort();
        this.udpServer = new UDPServer(serverPort, (packet, senderAddress, senderPort) -> {
            transferManager.handlePacket(packet, senderAddress, senderPort);
        });

        // Initialize peer discovery
        this.peerDiscovery = new PeerDiscovery(serverPort, peer -> {
            logger.info("Peer discovered: {}", peer);
            knownPeers.add(peer);
        });
    }

    /**
     * Initialize and start the service
     */
    public void initialize() throws IOException {
        if (initialized) {
            return;
        }

        // Start UDP server
        udpServer.start();
        logger.info("UDP server started on port {}", config.getUdpServerPort());

        // Initialize transfer manager
        transferManager.initialize(udpServer);
        transferManager.setFileOrganizer(fileOrganizer);

        // Start peer discovery
        peerDiscovery.start();
        logger.info("Peer discovery started");

        // Start cleanup scheduler
        startCleanupScheduler();

        initialized = true;
    }

    /**
     * Start cleanup scheduler
     */
    private void startCleanupScheduler() {
        scheduler = Executors.newScheduledThreadPool(1);
        scheduler.scheduleAtFixedRate(() -> {
            try {
                transferManager.cleanupCompletedSessions();
                transferManager.cleanupCompletedOutgoingSessions();
                storageManager.cleanupTempFiles(TimeUnit.HOURS.toMillis(TEMP_FILE_MAX_AGE_HOURS));
            } catch (Exception e) {
                logger.error("Error during cleanup", e);
            }
        }, CLEANUP_INITIAL_DELAY_HOURS, CLEANUP_PERIOD_HOURS, TimeUnit.HOURS);
    }

    /**
     * Get all discovered peers
     */
    public Set<Peer> getAllPeers() {
        Set<Peer> allPeers = ConcurrentHashMap.newKeySet();
        allPeers.addAll(peerDiscovery.getDiscoveredPeers());
        allPeers.addAll(knownPeers);
        return allPeers;
    }

    /**
     * Get only discovered peers (peers that are currently active on network)
     */
    public Set<Peer> getDiscoveredPeers() {
        return peerDiscovery.getDiscoveredPeers();
    }

    /**
     * Add peer manually
     */
    public boolean addPeer(String ipPort) {
        try {
            String[] parts = ipPort.split(":");
            if (parts.length != 2) {
                return false;
            }

            InetAddress address = InetAddress.getByName(parts[0].trim());
            int port = Integer.parseInt(parts[1].trim());

            Peer peer = new Peer(address, port);
            knownPeers.add(peer);
            logger.info("Added peer manually: {}", peer);
            return true;
        } catch (Exception e) {
            logger.error("Error adding peer: {}", ipPort, e);
            return false;
        }
    }

    /**
     * Remove peer
     */
    public boolean removePeer(Peer peer) {
        boolean removed = knownPeers.remove(peer);
        if (removed) {
            logger.info("Removed peer: {}", peer);
        }
        return removed;
    }

    /**
     * Refresh peer discovery
     */
    public void refreshPeers() {
        // Peer discovery runs automatically, just trigger a manual discovery
        // The discovery will happen automatically via scheduled broadcasts
        logger.info("Peer discovery refresh requested");
    }

    /**
     * Send file to peer
     */
    public CompletableFuture<Boolean> sendFile(File file, Peer peer) {
        return transferManager.sendFile(file, peer);
    }

    /**
     * Get active incoming transfer sessions (files being received)
     */
    public java.util.Map<String, TransferSession> getActiveSessions() {
        return transferManager.getActiveSessions();
    }

    /**
     * Get active outgoing transfer sessions (files being sent)
     */
    public java.util.Map<String, com.p2p.model.OutgoingTransferSession> getOutgoingSessions() {
        return transferManager.getOutgoingSessions();
    }

    /**
     * Get list of received files from organized and quarantine folders
     */
    public java.util.List<ReceivedFileInfo> getReceivedFiles() {
        java.util.List<ReceivedFileInfo> files = new java.util.ArrayList<>();

        // Get files from organized folder (recursively)
        addFilesFromDirectory(new File(storageManager.getOrganizedPath()), files, "SAFE");

        // Get files from quarantine folder
        addFilesFromDirectory(new File(storageManager.getQuarantinePath()), files, "QUARANTINED");

        // Sort by last modified (newest first)
        files.sort((a, b) -> Long.compare(b.getReceivedTimeMillis(), a.getReceivedTimeMillis()));

        return files;
    }

    private void addFilesFromDirectory(File directory, java.util.List<ReceivedFileInfo> files, String status) {
        if (!directory.exists() || !directory.isDirectory()) {
            return;
        }

        File[] dirFiles = directory.listFiles();
        if (dirFiles == null) {
            return;
        }

        for (File file : dirFiles) {
            if (file.isFile()) {
                files.add(new ReceivedFileInfo(
                        file.getName(),
                        file.getAbsolutePath(),
                        file.length(),
                        new java.util.Date(file.lastModified()),
                        status
                ));
            } else if (file.isDirectory()) {
                // Recursively search subdirectories
                addFilesFromDirectory(file, files, status);
            }
        }
    }

    /**
     * Received file information
     */
    public static class ReceivedFileInfo {
        private final String fileName;
        private final String filePath;
        private final long fileSize;
        private final java.util.Date receivedTime;
        private final String status;

        public ReceivedFileInfo(String fileName, String filePath, long fileSize, java.util.Date receivedTime, String status) {
            this.fileName = fileName;
            this.filePath = filePath;
            this.fileSize = fileSize;
            this.receivedTime = receivedTime;
            this.status = status;
        }

        public String getFileName() { return fileName; }
        public String getFilePath() { return filePath; }
        public long getFileSize() { return fileSize; }
        public java.util.Date getReceivedTime() { return receivedTime; }
        public long getReceivedTimeMillis() { return receivedTime.getTime(); }
        public String getStatus() { return status; }

        public String getFileSizeFormatted() {
            if (fileSize < 1024) {
                return fileSize + " B";
            } else if (fileSize < 1024 * 1024) {
                return String.format("%.2f KB", fileSize / 1024.0);
            } else if (fileSize < 1024 * 1024 * 1024) {
                return String.format("%.2f MB", fileSize / (1024.0 * 1024.0));
            } else {
                return String.format("%.2f GB", fileSize / (1024.0 * 1024.0 * 1024.0));
            }
        }
    }

    /**
     * Get server port
     */
    public int getServerPort() {
        return config.getUdpServerPort();
    }

    /**
     * Get storage paths
     */
    public StorageManager getStorageManager() {
        return storageManager;
    }

    /**
     * Shutdown service
     */
    public void shutdown() {
        try {
            if (scheduler != null) {
                scheduler.shutdown();
                if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    scheduler.shutdownNow();
                }
            }

            peerDiscovery.stop();
            udpServer.stop();
            transferManager.shutdown();

            logger.info("P2P Service shut down successfully");
        } catch (Exception e) {
            logger.error("Error during shutdown", e);
        }
    }

    /**
     * Check if service is initialized
     */
    public boolean isInitialized() {
        return initialized;
    }
}

