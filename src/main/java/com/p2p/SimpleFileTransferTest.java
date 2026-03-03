package com.p2p;

import com.p2p.config.AppConfig;
import com.p2p.model.Peer;
import com.p2p.model.TransferSession;
import com.p2p.network.PeerDiscovery;
import com.p2p.network.UDPServer;
import com.p2p.storage.StorageManager;
import com.p2p.transfer.TransferManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.Set;
import java.util.Scanner;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple test for core file transfer functionality without N8n integration
 * Full functionality: peer discovery, add peer, send file, view status
 * Only difference: No N8n webhook integration
 */
public class SimpleFileTransferTest {
    private static final Logger logger = LogManager.getLogger(SimpleFileTransferTest.class);
    
    private UDPServer udpServer;
    private TransferManager transferManager;
    private StorageManager storageManager;
    private PeerDiscovery peerDiscovery;
    private Set<Peer> knownPeers;
    private AppConfig config;
    private boolean running = true;
    
    public static void main(String[] args) {
        SimpleFileTransferTest test = new SimpleFileTransferTest();
        try {
            test.initialize();
            test.runTest();
        } catch (Exception e) {
            logger.error("Test failed", e);
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
        } finally {
            test.cleanup();
        }
    }
    
    /**
     * Initialize components
     */
    private void initialize() throws IOException {
        System.out.println("=== Simple File Transfer Test (No N8n) ===");
        System.out.println("Initializing components...");
        
        // Load config
        config = AppConfig.getInstance();
        System.out.println("Config loaded. Server port: " + config.getUdpServerPort());
        
        // Initialize storage
        storageManager = new StorageManager();
        System.out.println("Storage initialized");
        
        // Initialize known peers set
        knownPeers = ConcurrentHashMap.newKeySet();
        
        // Initialize transfer manager (without FileOrganizer/N8n)
        transferManager = new TransferManager(storageManager);
        System.out.println("Transfer manager initialized");
        
        // Initialize UDP server
        int serverPort = config.getUdpServerPort();
        udpServer = new UDPServer(serverPort, (packet, senderAddress, senderPort) -> {
            transferManager.handlePacket(packet, senderAddress, senderPort);
        });
        udpServer.start();
        System.out.println("UDP server started on port: " + serverPort);
        
        // Initialize transfer manager with UDP server
        transferManager.initialize(udpServer);
        // Note: NOT setting FileOrganizer - no N8n integration
        System.out.println("Transfer manager initialized with UDP server");
        
        // Initialize peer discovery
        peerDiscovery = new PeerDiscovery(serverPort, peer -> {
            logger.info("Peer discovered: {}", peer);
            knownPeers.add(peer);
        });
        peerDiscovery.start();
        System.out.println("Peer discovery started");
        
        // Note: FileReceiver and FileSender are managed by TransferManager
        // We don't need direct references for this test
        
        System.out.println("\n=== Initialization Complete ===");
        System.out.println("Note: N8n integration is DISABLED for this test\n");
    }
    
    /**
     * Run interactive test
     */
    private void runTest() {
        Scanner scanner = new Scanner(System.in);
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
                    executeMenuSelection(Integer.parseInt(input), scanner);
                } else {
                    // Traditional command format
                    String[] parts = input.split("\\s+", 2);
                    String cmd = parts[0].toLowerCase();
                    String args = parts.length > 1 ? parts[1] : "";
                    executeCommand(cmd, args, scanner);
                }
            } catch (Exception e) {
                System.out.println("Error: " + e.getMessage());
                logger.error("Error executing command: {}", input, e);
            }
        }
        
        scanner.close();
    }
    
    /**
     * Print main menu
     */
    private void printMainMenu() {
        System.out.println("\n═══════════════════════════════════════");
        System.out.println("           MENU CHINH (No N8n)");
        System.out.println("═══════════════════════════════════════");
        System.out.println("  1. Xem danh sach peers tren mang");
        System.out.println("  2. Them peer thu cong");
        System.out.println("  3. Gui file den peer");
        System.out.println("  4. Xem trang thai transfer");
        System.out.println("  5. Xem file da nhan");
        System.out.println("  6. Hien thi tro giup");
        System.out.println("  7. Thoat ung dung");
        System.out.println("═══════════════════════════════════════");
        System.out.println("(Hoac go lenh truc tiep: listpeers, addpeer, send, status, help, quit)");
    }
    
    /**
     * Execute menu selection by number
     */
    private void executeMenuSelection(int choice, Scanner scanner) {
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
                sendFileToSelectedPeer(filePath, scanner);
                break;
            case 4:
                showStatus();
                break;
            case 5:
                viewReceivedFiles();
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
    private void executeCommand(String cmd, String args, Scanner scanner) {
        switch (cmd) {
            case "help":
                printHelp();
                printMainMenu();
                break;
            case "addpeer":
                addPeer(args);
                break;
            case "listpeers":
                listPeers();
                break;
            case "send":
                if (args.isEmpty()) {
                    System.out.print("Nhap duong dan file: ");
                    String filePath = scanner.nextLine().trim();
                    sendFileToSelectedPeer(filePath, scanner);
                } else {
                    sendFileToSelectedPeer(args, scanner);
                }
                break;
            case "status":
                showStatus();
                break;
            case "quit":
            case "exit":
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
        System.out.println("  5. Xem file da nhan");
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
        System.out.println();
        System.out.println("Luu y: N8n integration da bi TAT trong test nay");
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
     * List all known peers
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
     * Format time ago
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
    private void sendFileToSelectedPeer(String filePath, Scanner scanner) {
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
     * View received files
     */
    private void viewReceivedFiles() {
        File incomingDir = new File(storageManager.getIncomingPath());
        
        if (!incomingDir.exists() || !incomingDir.isDirectory()) {
            System.out.println("Thu muc incoming khong ton tai!");
            return;
        }
        
        File[] files = incomingDir.listFiles();
        if (files == null || files.length == 0) {
            System.out.println("\nChua co file nao duoc nhan.");
            return;
        }
        
        System.out.println("\n=== Danh sach file da nhan ===");
        for (int i = 0; i < files.length; i++) {
            File file = files[i];
            System.out.println(String.format("%d. %s (%s)", 
                    i + 1, 
                    file.getName(), 
                    formatFileSize(file.length())));
        }
        System.out.println("==============================\n");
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
     * Cleanup resources
     */
    private void cleanup() {
        System.out.println("\nDang dong ket noi...");
        try {
            if (transferManager != null) {
                transferManager.shutdown();
            }
            if (peerDiscovery != null) {
                peerDiscovery.stop();
            }
            if (udpServer != null) {
                udpServer.stop();
            }
            System.out.println("Da dong tat ca ket noi.");
        } catch (Exception e) {
            logger.error("Error during cleanup", e);
        }
    }
}

