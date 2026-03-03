package com.p2p;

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
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Main application entry point for P2P File Sharing System
 * Provides CLI interface for peer management and file transfer operations
 */
public class P2PFileSharingApp {
    private static final Logger logger = LogManager.getLogger(P2PFileSharingApp.class);
    
    // CLI Commands
    private static final String CMD_HELP = "help";
    private static final String CMD_ADD_PEER = "addpeer";
    private static final String CMD_LIST_PEERS = "listpeers";
    private static final String CMD_SEND = "send";
    private static final String CMD_STATUS = "status";
    private static final String CMD_QUIT = "quit";
    private static final String CMD_EXIT = "exit";
    
    // Constants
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
    private final Scanner scanner;
    private ScheduledExecutorService scheduler;
    private boolean running;

    /**
     * Constructor - Initializes all components
     */
    public P2PFileSharingApp() throws IOException {
        this.config = AppConfig.getInstance();
        this.storageManager = new StorageManager();
        this.transferManager = new TransferManager(storageManager);
        this.fileOrganizer = new FileOrganizer(storageManager);
        this.knownPeers = ConcurrentHashMap.newKeySet();
        this.scanner = new Scanner(System.in);
        this.running = false;

        // Initialize UDP server
        int serverPort = config.getUdpServerPort();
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
     * Start the application
     */
    public void start() throws IOException {
        running = true;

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

        // Start CLI
        runCLI();

        // Shutdown
        shutdown();
    }

    /**
     * Start cleanup scheduler for temp files and completed sessions
     */
    private void startCleanupScheduler() {
        scheduler = Executors.newScheduledThreadPool(1);
        scheduler.scheduleAtFixedRate(() -> {
            try {
                transferManager.cleanupCompletedSessions();
                storageManager.cleanupTempFiles(TimeUnit.HOURS.toMillis(TEMP_FILE_MAX_AGE_HOURS));
            } catch (Exception e) {
                logger.error("Error during cleanup", e);
            }
        }, CLEANUP_INITIAL_DELAY_HOURS, CLEANUP_PERIOD_HOURS, TimeUnit.HOURS);
    }

    /**
     * Run CLI interface
     */
    private void runCLI() {
        printWelcomeMessage();
        printMainMenu();

        while (running) {
            System.out.print("\nChon lenh (1-7 hoac go lenh): ");
            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            try {
                // Check if input is a number (menu selection)
                if (input.matches("^[1-7]$")) {
                    executeMenuSelection(Integer.parseInt(input));
                } else {
                    // Traditional command format
                    String[] parts = input.split("\\s+", 2);
                    String cmd = parts[0].toLowerCase();
                    String args = parts.length > 1 ? parts[1] : "";
                    executeCommand(cmd, args);
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
                logger.error("Error executing command: {}", input, e);
            }
        }
    }

    /**
     * Print welcome message
     */
    private void printWelcomeMessage() {
        System.out.println("=== P2P File Sharing System ===");
        System.out.println("Server running on port: " + config.getUdpServerPort());
    }

    /**
     * Print main menu with numbered options
     */
    private void printMainMenu() {
        System.out.println("\n═══════════════════════════════════════");
        System.out.println("           MENU CHINH");
        System.out.println("═══════════════════════════════════════");
        System.out.println("  1. Xem danh sach peers tren mang");
        System.out.println("  2. Them peer thu cong");
        System.out.println("  3. Gui file den peer");
        System.out.println("  4. Xem trang thai transfer");
        System.out.println("  5. Quan ly peers");
        System.out.println("  6. Hien thi tro giup");
        System.out.println("  7. Thoat ung dung");
        System.out.println("═══════════════════════════════════════");
        System.out.println("(Hoac go lenh truc tiep: listpeers, addpeer, send, status, help, quit)");
    }

    /**
     * Execute menu selection by number
     */
    private void executeMenuSelection(int choice) {
        switch (choice) {
            case 1:
                listPeers();
                break;

            case 2:
                System.out.print("Nhap IP:Port (vi du: 192.168.1.100:9876): ");
                String peerInput = scanner.nextLine().trim();
                addPeer(peerInput);
                break;

            case 3:
                System.out.print("Nhap duong dan file: ");
                String filePath = scanner.nextLine().trim();
                sendFileToSelectedPeer(filePath);
                break;

            case 4:
                showStatus();
                break;

            case 5:
                managePeers();
                break;

            case 6:
                printHelp();
                printMainMenu();
                break;

            case 7:
                running = false;
                break;

            default:
                System.out.println("Lua chon khong hop le. Vui long chon 1-7.");
        }
    }

    /**
     * Execute CLI command
     */
    private void executeCommand(String cmd, String args) {
        switch (cmd) {
            case CMD_HELP:
                printHelp();
                printMainMenu();
                break;

            case CMD_ADD_PEER:
                addPeer(args);
                break;

            case CMD_LIST_PEERS:
                listPeers();
                break;

            case CMD_SEND:
                if (args.isEmpty()) {
                    System.out.print("Nhap duong dan file: ");
                    String filePath = scanner.nextLine().trim();
                    sendFileToSelectedPeer(filePath);
                } else {
                    sendFileToSelectedPeer(args);
                }
                break;

            case CMD_STATUS:
                showStatus();
                break;

            case CMD_QUIT:
            case CMD_EXIT:
                running = false;
                break;

            default:
                System.out.println("Unknown command: " + cmd);
                System.out.println("Type 'help' or '6' for available commands");
        }
    }

    /**
     * Print help message
     */
    private void printHelp() {
        System.out.println("\n═══════════════════════════════════════");
        System.out.println("           TRO GIUP");
        System.out.println("═══════════════════════════════════════");
        System.out.println("Cach 1: Su dung menu so");
        System.out.println("  1. Xem danh sach peers tren mang");
        System.out.println("  2. Them peer thu cong");
        System.out.println("  3. Gui file den peer");
        System.out.println("  4. Xem trang thai transfer");
        System.out.println("  5. Quan ly peers (xem chi tiet, xoa, refresh)");
        System.out.println("  6. Hien thi tro giup");
        System.out.println("  7. Thoat ung dung");
        System.out.println();
        System.out.println("Cach 2: Go lenh truc tiep");
        System.out.println("  listpeers            - Xem danh sach peers");
        System.out.println("  addpeer <ip>:<port>  - Them peer thu cong");
        System.out.println("  send <filepath>      - Gui file den peer");
        System.out.println("  status               - Xem trang thai transfer");
        System.out.println("  help                 - Hien thi tro giup nay");
        System.out.println("  quit/exit            - Thoat ung dung");
        System.out.println("═══════════════════════════════════════");
    }

    /**
     * Add peer manually
     */
    private void addPeer(String args) {
        if (args.isEmpty()) {
            System.out.println("Usage: addpeer <ip>:<port>");
            return;
        }

        String[] parts = args.split(":");
        if (parts.length != 2) {
            System.out.println("Invalid format. Use: <ip>:<port>");
            return;
        }

        try {
            InetAddress address = InetAddress.getByName(parts[0]);
            int port = Integer.parseInt(parts[1]);
            
            if (port < 1 || port > 65535) {
                System.out.println("Invalid port number. Must be between 1 and 65535");
                return;
            }
            
            Peer peer = new Peer(address, port);
            knownPeers.add(peer);
            peerDiscovery.addPeer(peer);
            System.out.println("Peer added: " + peer);
        } catch (NumberFormatException e) {
            System.out.println("Invalid port number: " + parts[1]);
        } catch (Exception e) {
            System.out.println("Error adding peer: " + e.getMessage());
            logger.error("Error adding peer", e);
        }
    }

    /**
     * List all known peers with detailed information
     */
    private void listPeers() {
        Set<Peer> allPeers = peerDiscovery.getDiscoveredPeers();
        allPeers.addAll(knownPeers);

        if (allPeers.isEmpty()) {
            System.out.println("\n═══════════════════════════════════════");
            System.out.println("        KHONG CO PEER NAO");
            System.out.println("═══════════════════════════════════════");
            System.out.println("Chua co peer nao duoc phat hien hoac them thu cong.");
            System.out.println("Su dung lenh '2' hoac 'addpeer' de them peer.");
            System.out.println("═══════════════════════════════════════\n");
            return;
        }

        System.out.println("\n═══════════════════════════════════════");
        System.out.println("      DANH SACH PEERS TREN MANG");
        System.out.println("═══════════════════════════════════════");
        
        Peer[] peerArray = allPeers.toArray(new Peer[0]);
        for (int i = 0; i < peerArray.length; i++) {
            Peer peer = peerArray[i];
            long timeSinceLastSeen = System.currentTimeMillis() - peer.getLastSeen();
            String timeAgo = formatTimeAgo(timeSinceLastSeen);
            
            System.out.println(String.format("  %d. %s:%d", i + 1, 
                    peer.getAddress().getHostAddress(), peer.getPort()));
            System.out.println(String.format("      Ten: %s", peer.getName()));
            System.out.println(String.format("      Thay lan cuoi: %s", timeAgo));
            System.out.println();
        }
        
        System.out.println("═══════════════════════════════════════");
        System.out.println("Tong cong: " + allPeers.size() + " peer(s)");
        System.out.println("═══════════════════════════════════════\n");
    }

    /**
     * Format time ago in Vietnamese
     */
    private String formatTimeAgo(long milliseconds) {
        long seconds = milliseconds / 1000;
        if (seconds < 60) {
            return seconds + " giay truoc";
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes + " phut truoc";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours + " gio truoc";
        }
        long days = hours / 24;
        return days + " ngay truoc";
    }

    /**
     * Select peer from list and send file
     */
    private void sendFileToSelectedPeer(String filePath) {
        if (filePath.isEmpty()) {
            System.out.println("Usage: send <filepath>");
            return;
        }

        File file = new File(filePath);
        if (!file.exists() || !file.isFile()) {
            System.out.println("File not found: " + filePath);
            return;
        }

        // Get all peers
        Set<Peer> allPeers = peerDiscovery.getDiscoveredPeers();
        allPeers.addAll(knownPeers);

        if (allPeers.isEmpty()) {
            System.out.println("\n═══════════════════════════════════════");
            System.out.println("        KHONG CO PEER NAO");
            System.out.println("═══════════════════════════════════════");
            System.out.println("Chua co peer nao. Vui long:");
            System.out.println("  1. Doi peer discovery tu dong tim peers");
            System.out.println("  2. Hoac them peer thu cong bang lenh '2'");
            System.out.println("═══════════════════════════════════════\n");
            return;
        }

        // Display peers for selection
        System.out.println("\n═══════════════════════════════════════");
        System.out.println("      CHON PEER DE GUI FILE");
        System.out.println("═══════════════════════════════════════");
        System.out.println("File: " + file.getName() + " (" + formatFileSize(file.length()) + ")");
        System.out.println();
        
        Peer[] peerArray = allPeers.toArray(new Peer[0]);
        for (int i = 0; i < peerArray.length; i++) {
            Peer peer = peerArray[i];
            System.out.println(String.format("  %d. %s:%d (%s)", 
                    i + 1, 
                    peer.getAddress().getHostAddress(), 
                    peer.getPort(),
                    peer.getName()));
        }
        System.out.println("  0. Huy");
        System.out.println("═══════════════════════════════════════");

        System.out.print("Chon peer (1-" + peerArray.length + " hoac 0 de huy): ");
        try {
            int selection = Integer.parseInt(scanner.nextLine());
            
            if (selection == 0) {
                System.out.println("Da huy gui file.");
                return;
            }
            
            if (selection < 1 || selection > peerArray.length) {
                System.out.println("Lua chon khong hop le!");
                return;
            }

            Peer selectedPeer = peerArray[selection - 1];
            System.out.println("\n═══════════════════════════════════════");
            System.out.println("Dang gui file den: " + selectedPeer.getAddress().getHostAddress() + ":" + selectedPeer.getPort());
            System.out.println("═══════════════════════════════════════\n");

            CompletableFuture<Boolean> future = transferManager.sendFile(file, selectedPeer);
            future.thenAccept(success -> {
                if (success) {
                    System.out.println("\n✅ File da duoc gui thanh cong!");
                } else {
                    System.out.println("\n❌ Gui file that bai!");
                }
            }).exceptionally(throwable -> {
                logger.error("Error in file transfer", throwable);
                System.out.println("\n❌ Loi khi gui file: " + throwable.getMessage());
                return null;
            });

            System.out.println("Transfer da bat dau. Su dung lenh '4' de xem trang thai.");
        } catch (NumberFormatException e) {
            System.out.println("Lua chon khong hop le. Vui long nhap so.");
        }
    }

    /**
     * Format file size
     */
    private String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.2f KB", bytes / 1024.0);
        } else if (bytes < 1024 * 1024 * 1024) {
            return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
        } else {
            return String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }
    }

    /**
     * Manage peers menu
     */
    private void managePeers() {
        Set<Peer> allPeers = peerDiscovery.getDiscoveredPeers();
        allPeers.addAll(knownPeers);

        if (allPeers.isEmpty()) {
            System.out.println("\nChua co peer nao de quan ly.");
            return;
        }

        System.out.println("\n═══════════════════════════════════════");
        System.out.println("         QUAN LY PEERS");
        System.out.println("═══════════════════════════════════════");
        System.out.println("  1. Xem chi tiet peer");
        System.out.println("  2. Xoa peer khoi danh sach");
        System.out.println("  3. Lam moi danh sach peers");
        System.out.println("  0. Quay lai menu chinh");
        System.out.println("═══════════════════════════════════════");
        System.out.print("Chon: ");

        try {
            int choice = Integer.parseInt(scanner.nextLine());
            switch (choice) {
                case 1:
                    showPeerDetails();
                    break;
                case 2:
                    removePeer();
                    break;
                case 3:
                    refreshPeers();
                    break;
                case 0:
                    return;
                default:
                    System.out.println("Lua chon khong hop le.");
            }
        } catch (NumberFormatException e) {
            System.out.println("Lua chon khong hop le.");
        }
    }

    /**
     * Show detailed information about a peer
     */
    private void showPeerDetails() {
        Set<Peer> allPeers = peerDiscovery.getDiscoveredPeers();
        allPeers.addAll(knownPeers);

        if (allPeers.isEmpty()) {
            System.out.println("Chua co peer nao.");
            return;
        }

        Peer[] peerArray = allPeers.toArray(new Peer[0]);
        System.out.println("\nChon peer de xem chi tiet:");
        for (int i = 0; i < peerArray.length; i++) {
            System.out.println("  " + (i + 1) + ". " + peerArray[i].getAddress().getHostAddress() + ":" + peerArray[i].getPort());
        }
        System.out.print("Chon: ");

        try {
            int selection = Integer.parseInt(scanner.nextLine()) - 1;
            if (selection < 0 || selection >= peerArray.length) {
                System.out.println("Lua chon khong hop le.");
                return;
            }

            Peer peer = peerArray[selection];
            System.out.println("\n═══════════════════════════════════════");
            System.out.println("      THONG TIN CHI TIET PEER");
            System.out.println("═══════════════════════════════════════");
            System.out.println("IP Address: " + peer.getAddress().getHostAddress());
            System.out.println("Port: " + peer.getPort());
            System.out.println("Ten: " + peer.getName());
            System.out.println("Thay lan cuoi: " + formatTimeAgo(System.currentTimeMillis() - peer.getLastSeen()));
            System.out.println("═══════════════════════════════════════\n");
        } catch (NumberFormatException e) {
            System.out.println("Lua chon khong hop le.");
        }
    }

    /**
     * Remove peer from list
     */
    private void removePeer() {
        Set<Peer> allPeers = peerDiscovery.getDiscoveredPeers();
        allPeers.addAll(knownPeers);

        if (allPeers.isEmpty()) {
            System.out.println("Chua co peer nao.");
            return;
        }

        Peer[] peerArray = allPeers.toArray(new Peer[0]);
        System.out.println("\nChon peer de xoa:");
        for (int i = 0; i < peerArray.length; i++) {
            System.out.println("  " + (i + 1) + ". " + peerArray[i].getAddress().getHostAddress() + ":" + peerArray[i].getPort());
        }
        System.out.print("Chon: ");

        try {
            int selection = Integer.parseInt(scanner.nextLine()) - 1;
            if (selection < 0 || selection >= peerArray.length) {
                System.out.println("Lua chon khong hop le.");
                return;
            }

            Peer peer = peerArray[selection];
            knownPeers.remove(peer);
            peerDiscovery.removePeer(peer);
            System.out.println("Da xoa peer: " + peer.getAddress().getHostAddress() + ":" + peer.getPort());
        } catch (NumberFormatException e) {
            System.out.println("Lua chon khong hop le.");
        }
    }

    /**
     * Refresh peers list
     */
    private void refreshPeers() {
        System.out.println("\nDang lam moi danh sach peers...");
        // Peer discovery tu dong cap nhat, chi can hien thi lai
        listPeers();
        System.out.println("Da lam moi danh sach peers.");
    }

    /**
     * Send file to peer (legacy method for command line)
     */
    private void sendFile(String filePath) {
        sendFileToSelectedPeer(filePath);
    }

    /**
     * Show transfer status
     */
    private void showStatus() {
        var sessions = transferManager.getActiveSessions();
        if (sessions.isEmpty()) {
            System.out.println("No active transfers");
            return;
        }

        System.out.println("\nActive transfers:");
        for (TransferSession session : sessions.values()) {
            System.out.println("  " + session);
        }
        System.out.println();
    }

    /**
     * Shutdown application gracefully
     */
    private void shutdown() {
        System.out.println("Shutting down...");
        running = false;
        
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
            scanner.close();
            
            logger.info("Application shut down successfully");
        } catch (Exception e) {
            logger.error("Error during shutdown", e);
        }
    }

    /**
     * Main method
     */
    public static void main(String[] args) {
        try {
            P2PFileSharingApp app = new P2PFileSharingApp();
            app.start();
        } catch (Exception e) {
            logger.error("Error starting application", e);
            System.err.println("Failed to start application: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}

