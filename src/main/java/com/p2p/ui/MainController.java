package com.p2p.ui;

import com.p2p.config.AppConfig;
import com.p2p.model.Peer;
import com.p2p.service.P2PService;
import com.p2p.util.JsonUtil;
import com.p2p.webhook.N8nClient;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Main Controller for JavaFX UI
 */
public class MainController {
    private static final Logger logger = LogManager.getLogger(MainController.class);

    private P2PService p2pService;
    private ScheduledExecutorService updateScheduler;
    private N8nClient n8nClient;

    // Nếu bạn đã thêm 2 config này vào AppConfig thì dùng. Nếu chưa có, hãy set cứng 5000/10000 ở đây.
    private final long peerOfflineTimeoutMs = AppConfig.getInstance().getPeerOfflineTimeoutMs();
    private final long peerRemoveTimeoutMs  = AppConfig.getInstance().getPeerRemoveTimeoutMs();

    // ===================== Navigation (Sidebar) =====================
    @FXML private ToggleGroup navGroup;
    @FXML private ToggleButton navPeersButton;
    @FXML private ToggleButton navTransfersButton;
    @FXML private ToggleButton navReceivedButton;
    @FXML private StackPane contentStack;
    @FXML private VBox peersView;
    @FXML private VBox transfersView;
    @FXML private VBox receivedView;

    // Top badges
    @FXML private Label topPeersBadge;
    @FXML private Label topTransfersBadge;

    // Filters
    @FXML private TextField peerSearchField;
    @FXML private CheckBox showOfflineCheck;
    @FXML private TextField receivedSearchField;

    // Summary labels
    @FXML private Label peerSummaryLabel;
    @FXML private Label transferSummaryLabel;

    // ===================== Peer Table =====================
    @FXML private TableView<PeerTableModel> peerTable;
    @FXML private TableColumn<PeerTableModel, String> peerIpColumn;
    @FXML private TableColumn<PeerTableModel, String> peerNameColumn;
    @FXML private TableColumn<PeerTableModel, String> peerLastSeenColumn;
    @FXML private TableColumn<PeerTableModel, String> peerStatusColumn;
    private final ObservableList<PeerTableModel> peerList = FXCollections.observableArrayList();

    // ===================== Transfer Table =====================
    @FXML private TableView<TransferTableModel> transferTable;
    @FXML private TableColumn<TransferTableModel, String> transferFileColumn;
    @FXML private TableColumn<TransferTableModel, String> transferPeerColumn;
    @FXML private TableColumn<TransferTableModel, String> transferProgressColumn;
    @FXML private TableColumn<TransferTableModel, String> transferStatusColumn;
    @FXML private TableColumn<TransferTableModel, String> transferSpeedColumn;
    private final ObservableList<TransferTableModel> transferList = FXCollections.observableArrayList();

    // ===================== Received Files Table =====================
    @FXML private TableView<ReceivedFileTableModel> receivedFilesTable;
    @FXML private TableColumn<ReceivedFileTableModel, String> receivedFileNameColumn;
    @FXML private TableColumn<ReceivedFileTableModel, String> receivedAiLabelColumn;
    @FXML private TableColumn<ReceivedFileTableModel, String> receivedAiConfidenceColumn;
    @FXML private TableColumn<ReceivedFileTableModel, String> receivedFileSizeColumn;
    @FXML private TableColumn<ReceivedFileTableModel, String> receivedFileDateColumn;
    @FXML private TableColumn<ReceivedFileTableModel, String> receivedFileStatusColumn;
    @FXML private TableColumn<ReceivedFileTableModel, String> receivedFileActionColumn;
    private final ObservableList<ReceivedFileTableModel> receivedFilesList = FXCollections.observableArrayList();

    // Status
    @FXML private Label statusLabel;
    @FXML private Label serverPortLabel;

    // Track notifications for newly received files
    private Set<String> knownReceivedFiles = new HashSet<>();

    public void setP2PService(P2PService service) {
        this.p2pService = service;
        this.n8nClient = new N8nClient();
    }

    @FXML
    public void initialize() {
        setupNavigation();
        setupFilters();
        setupPeerTable();
        setupTransferTable();
        setupReceivedFilesTable();
        updateServerPort();
        startAutoUpdate();
    }

    // ===================== Navigation & Filters =====================

    private void setupNavigation() {
        if (navGroup == null) return;

        selectView(navPeersButton);

        navGroup.selectedToggleProperty().addListener((obs, old, now) -> {
            if (now == null) return;
            if (now == navPeersButton) selectView(navPeersButton);
            else if (now == navTransfersButton) selectView(navTransfersButton);
            else if (now == navReceivedButton) selectView(navReceivedButton);
        });
    }

    private void selectView(ToggleButton selected) {
        showPane(peersView, selected == navPeersButton);
        showPane(transfersView, selected == navTransfersButton);
        showPane(receivedView, selected == navReceivedButton);
    }

    private void showPane(Region pane, boolean show) {
        if (pane == null) return;
        pane.setVisible(show);
        pane.setManaged(show);
    }

    private void setupFilters() {
        if (peerSearchField != null) {
            peerSearchField.textProperty().addListener((o, a, b) -> updatePeerList());
        }
        if (showOfflineCheck != null) {
            showOfflineCheck.selectedProperty().addListener((o, a, b) -> updatePeerList());
        }
        if (receivedSearchField != null) {
            receivedSearchField.textProperty().addListener((o, a, b) -> updateReceivedFilesList());
        }
    }

    // ===================== Tables Setup =====================

    private void setupPeerTable() {
        peerIpColumn.setCellValueFactory(new PropertyValueFactory<>("ipPort"));
        peerNameColumn.setCellValueFactory(new PropertyValueFactory<>("name"));
        peerLastSeenColumn.setCellValueFactory(new PropertyValueFactory<>("lastSeen"));
        peerStatusColumn.setCellValueFactory(new PropertyValueFactory<>("status"));

        // Colorful status column
        peerStatusColumn.setCellFactory(column -> new TableCell<PeerTableModel, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("status-online", "status-offline");
                if (empty || item == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                setText(item);
                setAlignment(Pos.CENTER);
                if ("Online".equalsIgnoreCase(item)) getStyleClass().add("status-online");
                else getStyleClass().add("status-offline");
            }
        });

        peerTable.setPlaceholder(new Label("Không phát hiện peer nào. Vui lòng đợi hoặc thêm peer thủ công."));
        peerTable.setItems(peerList);
    }

    private void setupTransferTable() {
        transferFileColumn.setCellValueFactory(new PropertyValueFactory<>("fileName"));
        transferPeerColumn.setCellValueFactory(new PropertyValueFactory<>("peer"));
        transferProgressColumn.setCellValueFactory(new PropertyValueFactory<>("progress"));
        transferStatusColumn.setCellValueFactory(new PropertyValueFactory<>("status"));
        transferSpeedColumn.setCellValueFactory(new PropertyValueFactory<>("speed"));

        // Progress as bar
        transferProgressColumn.setCellFactory(col -> new TableCell<TransferTableModel, String>() {
            private final ProgressBar bar = new ProgressBar(0);
            private final Label text = new Label();
            private final HBox box = new HBox(8, bar, text);

            {
                bar.setPrefWidth(90);
                box.setAlignment(Pos.CENTER_LEFT);
                box.getStyleClass().add("progress-cell");
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                double p = 0;
                try {
                    String s = item.replace("%", "").trim();
                    p = Double.parseDouble(s) / 100.0;
                } catch (Exception ignore) {}
                bar.setProgress(Math.max(0, Math.min(1, p)));
                text.setText(item);
                setGraphic(box);
                setText(null);
            }
        });

        // Colorful status column
        transferStatusColumn.setCellFactory(column -> new TableCell<TransferTableModel, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("status-complete", "status-error", "status-pending", "status-info");
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                setText(item);
                setAlignment(Pos.CENTER);
                String status = item.toUpperCase(Locale.ROOT);
                if (status.contains("COMPLETE") || status.contains("SUCCESS")) getStyleClass().add("status-complete");
                else if (status.contains("ERROR") || status.contains("FAIL")) getStyleClass().add("status-error");
                else if (status.contains("PENDING") || status.contains("IN_PROGRESS")) getStyleClass().add("status-pending");
                else getStyleClass().add("status-info");
            }
        });

        transferTable.setPlaceholder(new Label("Không có transfer nào đang diễn ra."));
        transferTable.setItems(transferList);
    }

    private void setupReceivedFilesTable() {
        receivedFileNameColumn.setCellValueFactory(new PropertyValueFactory<>("fileName"));
        receivedFileSizeColumn.setCellValueFactory(new PropertyValueFactory<>("fileSize"));
        receivedFileDateColumn.setCellValueFactory(new PropertyValueFactory<>("receivedDate"));
        receivedFileStatusColumn.setCellValueFactory(new PropertyValueFactory<>("status"));

        // AI columns (Label + Confidence)
        if (receivedAiLabelColumn != null) {
            receivedAiLabelColumn.setCellValueFactory(new PropertyValueFactory<>("aiLabel"));
            receivedAiLabelColumn.setCellFactory(col -> new TableCell<ReceivedFileTableModel, String>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty) { setText(null); setTooltip(null); return; }
                    setText(item == null || item.isBlank() ? "-" : item);

                    ReceivedFileTableModel row = null;
                    if (getIndex() >= 0 && getIndex() < getTableView().getItems().size()) {
                        row = getTableView().getItems().get(getIndex());
                    }
                    if (row != null && row.getAiSummary() != null && !row.getAiSummary().isBlank()) {
                        setTooltip(new Tooltip(row.getAiSummary()));
                    } else setTooltip(null);
                }
            });
        }
        if (receivedAiConfidenceColumn != null) {
            receivedAiConfidenceColumn.setCellValueFactory(new PropertyValueFactory<>("aiConfidence"));
        }

        // Colorful status column
        receivedFileStatusColumn.setCellFactory(column -> new TableCell<ReceivedFileTableModel, String>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("status-quarantined", "status-complete", "status-error", "status-pending", "status-info");
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                setText(item);
                setAlignment(Pos.CENTER);

                String status = item.toUpperCase(Locale.ROOT);
                if (status.contains("QUARANTINED")) getStyleClass().add("status-quarantined");
                else if (status.contains("ORGANIZED") || status.contains("SAFE") || status.contains("COMPLETE")) getStyleClass().add("status-complete");
                else if (status.contains("ERROR") || status.contains("FAIL")) getStyleClass().add("status-error");
                else if (status.contains("PENDING")) getStyleClass().add("status-pending");
                else getStyleClass().add("status-info");
            }
        });

        // Action column with open folder
        receivedFileActionColumn.setCellFactory(column -> new TableCell<ReceivedFileTableModel, String>() {
            private final Button openButton = new Button("Open");

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty) {
                    setGraphic(null);
                    return;
                }
                ReceivedFileTableModel file = getTableView().getItems().get(getIndex());
                openButton.getStyleClass().removeAll("secondary");
                openButton.getStyleClass().add("secondary");
                openButton.setStyle("-fx-font-size: 11px; -fx-padding: 4 8;");
                openButton.setOnAction(e -> openFileFolder(file.getFilePath()));
                setGraphic(openButton);
                setAlignment(Pos.CENTER);
            }
        });

        receivedFilesTable.setItems(receivedFilesList);
    }

    // ===================== Auto update =====================

    private void updateServerPort() {
        if (p2pService != null && serverPortLabel != null) {
            serverPortLabel.setText("Port: " + p2pService.getServerPort());
        }
    }

    private void startAutoUpdate() {
        updateScheduler = Executors.newScheduledThreadPool(1);
        updateScheduler.scheduleAtFixedRate(() -> Platform.runLater(() -> {
            updatePeerList();
            updateTransferList();
            updateReceivedFilesList();
        }), 0, 2, TimeUnit.SECONDS);
    }

    private void updatePeerList() {
        if (p2pService == null) return;

        Set<Peer> allPeers = p2pService.getAllPeers();
        Set<Peer> discoveredPeers = p2pService.getDiscoveredPeers();

        String q = peerSearchField != null ? peerSearchField.getText() : "";
        q = (q == null) ? "" : q.trim().toLowerCase(Locale.ROOT);
        boolean showOffline = showOfflineCheck == null || showOfflineCheck.isSelected();

        peerList.clear();

        int onlineCount = 0;
        long now = System.currentTimeMillis();

        for (Peer peer : allPeers) {
            long timeSinceLastSeen = Math.max(0, now - peer.getLastSeen());

            boolean isDiscovered = discoveredPeers.stream().anyMatch(p ->
                    p.getAddress().equals(peer.getAddress()) && p.getPort() == peer.getPort());

            boolean isOnline = isDiscovered && timeSinceLastSeen <= peerOfflineTimeoutMs;
            if (isOnline) onlineCount++;

            if (!showOffline && !isOnline) continue;

            String ipPort = peer.getAddress().getHostAddress() + ":" + peer.getPort();
            String name = peer.getName() == null ? "" : peer.getName();

            if (!q.isEmpty()) {
                String hay = (ipPort + " " + name).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }

            String timeAgo = formatTimeAgo(timeSinceLastSeen);
            peerList.add(new PeerTableModel(ipPort, name, timeAgo, isOnline ? "Online" : "Offline"));
        }

        if (peerSummaryLabel != null) peerSummaryLabel.setText("Peers: " + peerList.size() + " • Online: " + onlineCount);
        if (topPeersBadge != null) topPeersBadge.setText("Peers: " + onlineCount);
        if (statusLabel != null) statusLabel.setText("Peers online: " + onlineCount);
    }

    private void updateTransferList() {
        if (p2pService == null) return;

        Map<String, com.p2p.model.OutgoingTransferSession> outgoingSessions = p2pService.getOutgoingSessions();
        Set<Peer> discoveredPeers = p2pService.getDiscoveredPeers();

        transferList.clear();
        int activeCount = 0;

        for (com.p2p.model.OutgoingTransferSession session : outgoingSessions.values()) {
            Peer sessionPeer = session.getPeer();

            boolean isDiscovered = discoveredPeers.stream()
                    .anyMatch(p -> p.getAddress().equals(sessionPeer.getAddress()) && p.getPort() == sessionPeer.getPort());

            if (!isDiscovered) continue;

            activeCount++;

            String fileName = session.getFile().getName();
            String peer = sessionPeer.getAddress().getHostAddress() + ":" + sessionPeer.getPort();
            String progress = String.format(Locale.US, "%.2f%%", session.getProgress());
            String status = session.getStatus().toString();
            String speed = "N/A"; // TODO: compute speed if you track bytes/time

            transferList.add(new TransferTableModel(fileName, peer, progress, status, speed));
        }

        if (transferSummaryLabel != null) transferSummaryLabel.setText("Active: " + activeCount);
        if (topTransfersBadge != null) topTransfersBadge.setText("Transfers: " + activeCount);
    }

    private void updateReceivedFilesList() {
        if (p2pService == null) return;

        List<P2PService.ReceivedFileInfo> files = p2pService.getReceivedFiles();

        // detect new files (notify)
        Set<String> current = new HashSet<>();
        for (P2PService.ReceivedFileInfo f : files) {
            String key = f.getFilePath() + "_" + f.getReceivedTimeMillis();
            current.add(key);
            if (!knownReceivedFiles.contains(key)) {
                Platform.runLater(() -> showReceivedFileNotification(f));
            }
        }
        knownReceivedFiles = current;

        // search filter
        String q = receivedSearchField != null ? receivedSearchField.getText() : "";
        q = (q == null) ? "" : q.trim().toLowerCase(Locale.ROOT);

        // newest first, max 50
        receivedFilesList.clear();
        List<P2PService.ReceivedFileInfo> recent = files.stream()
                .sorted((a, b) -> Long.compare(b.getReceivedTimeMillis(), a.getReceivedTimeMillis()))
                .limit(50)
                .toList();

        for (P2PService.ReceivedFileInfo f : recent) {
            String fileName = f.getFileName();
            if (!q.isEmpty() && (fileName == null || !fileName.toLowerCase(Locale.ROOT).contains(q))) continue;

            String fileSize = f.getFileSizeFormatted();
            String receivedDate = formatDate(f.getReceivedTime());
            String status = f.getStatus();
            String filePath = f.getFilePath();

            AiMeta ai = readAiMeta(filePath);

            receivedFilesList.add(new ReceivedFileTableModel(
                    fileName,
                    ai.label,
                    ai.confidence,
                    ai.summary,
                    fileSize,
                    receivedDate,
                    status,
                    filePath
            ));
        }
    }

    // ===================== Handlers called by FXML =====================

    @FXML
    private void handleSendFile() {
        if (p2pService == null) {
            showError("Service Error", "P2P service not initialized", "Please restart application.");
            return;
        }

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select File to Send");
        File file = fileChooser.showOpenDialog(MainApplication.getPrimaryStage());
        if (file == null) return;

        Peer selectedPeer = showPeerSelectionDialog();
        if (selectedPeer == null) return;

        if (statusLabel != null) {
            statusLabel.setText("Sending: " + file.getName() + " → " + selectedPeer.getAddress().getHostAddress());
        }

        p2pService.sendFile(file, selectedPeer).thenAccept(success -> Platform.runLater(() -> {
            if (success) {
                if (statusLabel != null) statusLabel.setText("Sent successfully: " + file.getName());
            } else {
                if (statusLabel != null) statusLabel.setText("Send failed: " + file.getName());
                showError("Send File Error", "Failed to send file", "The file transfer failed. Please check logs.");
            }
            updateTransferList();
        })).exceptionally(e -> {
            Platform.runLater(() -> {
                if (statusLabel != null) statusLabel.setText("Error sending file: " + e.getMessage());
                showError("Send File Error", "Failed to send file", e.getMessage());
            });
            return null;
        });
    }

    private Peer showPeerSelectionDialog() {
        Set<Peer> discoveredPeers = p2pService.getDiscoveredPeers();
        if (discoveredPeers.isEmpty()) {
            showError("Không có Peer", "Không phát hiện peer nào",
                    "Không có peer nào đang online.\n\nVui lòng:\n- Đợi peer discovery\n- Hoặc thêm peer thủ công\n- Đảm bảo peer đang chạy");
            return null;
        }

        ChoiceDialog<Peer> dialog = new ChoiceDialog<>(discoveredPeers.iterator().next(), discoveredPeers);
        dialog.setTitle("Select Peer");
        dialog.setHeaderText("Choose a peer to send file to:");
        dialog.setContentText("Peer:");
        return dialog.showAndWait().orElse(null);
    }

    @FXML
    private void handleAddPeer() {
        if (p2pService == null) return;

        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Add Peer");
        dialog.setHeaderText("Enter peer IP:Port");
        dialog.setContentText("IP:Port (e.g., 192.168.1.100:9876):");

        dialog.showAndWait().ifPresent(ipPort -> {
            if (p2pService.addPeer(ipPort)) {
                if (statusLabel != null) statusLabel.setText("Peer added: " + ipPort);
                updatePeerList();
            } else {
                showError("Add Peer Error", "Invalid format", "Please use format: IP:Port (e.g., 192.168.1.100:9876)");
            }
        });
    }

    @FXML
    private void handleRemovePeer() {
        if (p2pService == null) return;

        PeerTableModel selected = peerTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showError("No Selection", "No peer selected", "Please select a peer to remove.");
            return;
        }

        Set<Peer> peers = p2pService.getAllPeers();
        for (Peer peer : peers) {
            String ipPort = peer.getAddress().getHostAddress() + ":" + peer.getPort();
            if (ipPort.equals(selected.getIpPort())) {
                p2pService.removePeer(peer);
                if (statusLabel != null) statusLabel.setText("Peer removed: " + ipPort);
                updatePeerList();
                return;
            }
        }
    }

    @FXML
    private void handleRefreshPeers() {
        if (p2pService == null) return;
        p2pService.refreshPeers();
        updatePeerList();
        if (statusLabel != null) statusLabel.setText("Refreshing peers...");
    }

    @FXML
    private void handleRefreshTransfers() {
        updateTransferList();
    }

    @FXML
    private void handleRefreshReceivedFiles() {
        updateReceivedFilesList();
    }

    @FXML
    private void handleAnalyzeFileWithN8n() {
        if (n8nClient == null) n8nClient = new N8nClient();

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select File to Analyze with N8n");
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("All Files", "*.*"),
                new FileChooser.ExtensionFilter("Text Files", "*.txt", "*.csv", "*.json", "*.xml"),
                new FileChooser.ExtensionFilter("Documents", "*.doc", "*.docx", "*.pdf"),
                new FileChooser.ExtensionFilter("Spreadsheets", "*.xls", "*.xlsx", "*.csv"),
                new FileChooser.ExtensionFilter("Images", "*.jpg", "*.jpeg", "*.png", "*.gif")
        );

        File file = fileChooser.showOpenDialog(MainApplication.getPrimaryStage());
        if (file == null) return;
        if (!file.exists()) {
            showError("File Not Found", "File does not exist", "The selected file no longer exists: " + file.getAbsolutePath());
            return;
        }

        long maxSize = 10 * 1024 * 1024;
        if (file.length() > maxSize) {
            showWarning("File Too Large", "File size exceeds limit",
                    String.format("File size: %s\nMaximum size for analysis: 10 MB\n\nPlease select a smaller file.", formatFileSize(file.length())));
            return;
        }

        if (statusLabel != null) statusLabel.setText("Analyzing with N8n: " + file.getName() + "...");

        n8nClient.sendFileForAnalysis(file, null).thenAccept(label -> Platform.runLater(() -> {
            String message = String.format("File analyzed successfully!\n\nFile: %s\nResult: %s", file.getName(), label);
            showInfo("Analysis Complete", "N8n AI Analysis Result", message);
            if (statusLabel != null) statusLabel.setText("Analysis complete: " + file.getName() + " → " + label);
        })).exceptionally(e -> {
            Platform.runLater(() -> {
                showError("Analysis Error", "Failed to analyze file",
                        "Error: " + e.getMessage() + "\n\nPlease check:\n- N8n is running\n- Webhook URL is correct\n- Network connection");
                if (statusLabel != null) statusLabel.setText("Analysis failed: " + file.getName());
            });
            return null;
        });
    }

    @FXML
    private void handleOpenIncomingFolder() {
        if (p2pService == null) return;
        openFolder(p2pService.getStorageManager().getIncomingPath());
    }

    @FXML
    private void handleOpenOrganizedFolder() {
        if (p2pService == null) return;
        openFolder(p2pService.getStorageManager().getOrganizedPath());
    }

    @FXML
    private void handleOpenQuarantineFolder() {
        if (p2pService == null) return;
        openFolder(p2pService.getStorageManager().getQuarantinePath());
    }

    @FXML
    private void handleSettings() {
        String current = AppConfig.getInstance().getNotifyEmail();

        TextInputDialog dialog = new TextInputDialog(current == null ? "" : current);
        dialog.setTitle("Settings");
        dialog.setHeaderText("Notification Email");
        dialog.setContentText("Nhập email để nhận thông báo khi có file mới (để trống nếu không dùng):");

        dialog.showAndWait().ifPresent(email -> {
            String e = email == null ? "" : email.trim();

            // Allow empty (disable)
            if (!e.isEmpty() && !isValidEmail(e)) {
                showError("Invalid Email", "Email không hợp lệ",
                        "Vui lòng nhập email đúng định dạng, ví dụ: example@gmail.com\nHoặc để trống nếu không cần gửi mail.");
                return;
            }

            AppConfig.getInstance().setNotifyEmail(e);
            AppConfig.getInstance().saveUserOverrides();

            statusLabel.setText(e.isEmpty()
                    ? "Notification email: (disabled)"
                    : "Notification email set: " + e);

            showInfo("Saved", "Đã lưu cấu hình",
                    "Email nhận thông báo: " + (e.isEmpty() ? "(disabled)" : e) +
                            "\nFile config: " + AppConfig.getInstance().getUserConfigPath().toAbsolutePath());
        });
    }

    private boolean isValidEmail(String email) {
        return email != null && email.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$");
    }


    @FXML
    private void handleAbout() {
        showInfo("About", "P2P File Sharing System",
                "Version 1.0.0\n\n" +
                        "Peer-to-peer file sharing with MIME detection, security checking,\n" +
                        "AI semantic labeling and n8n automation.\n\n" +
                        "Core:\n" +
                        "- UDP transfer (chunk + ACK/Retry)\n" +
                        "- SHA-256 checksum validation\n" +
                        "- MIME detection (Apache Tika)\n" +
                        "- Security quarantine\n" +
                        "- AI label + automation");
    }

    @FXML
    private void handleExit() {
        try {
            if (updateScheduler != null) updateScheduler.shutdownNow();
        } catch (Exception ignore) {}

        try {
            if (p2pService != null) p2pService.shutdown();
        } catch (Exception e) {
            logger.warn("Error shutting down service: {}", e.getMessage());
        }

        Platform.exit();
    }

    // ===================== Helpers: AI sidecar meta =====================

    private static class AiMeta {
        final String label;
        final String confidence;
        final String summary;
        AiMeta(String label, String confidence, String summary) {
            this.label = label;
            this.confidence = confidence;
            this.summary = summary;
        }
    }

    private AiMeta readAiMeta(String filePath) {
        return new AiMeta("-", "-", "");
    }

    // ===================== Notifications & formatting =====================

    private void showReceivedFileNotification(P2PService.ReceivedFileInfo file) {
        if (statusLabel == null) return;

        String message = String.format("New file received: %s (%s) - %s",
                file.getFileName(), file.getFileSizeFormatted(), file.getStatus());
        statusLabel.setText(message);

        if ("QUARANTINED".equalsIgnoreCase(file.getStatus())) {
            showWarning("File Quarantined",
                    "A file has been quarantined",
                    String.format("File: %s\nSize: %s\nStatus: %s",
                            file.getFileName(), file.getFileSizeFormatted(), file.getStatus()));
        }
    }

    private String formatDate(Date date) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        return sdf.format(date);
    }

    private void openFileFolder(String filePath) {
        try {
            File file = new File(filePath);
            File folder = file.getParentFile();
            if (folder != null && folder.exists()) {
                Desktop.getDesktop().open(folder);
            } else {
                showError("Folder Not Found", "Folder does not exist", filePath);
            }
        } catch (IOException e) {
            showError("Error", "Cannot open folder", e.getMessage());
        }
    }

    private void openFolder(String path) {
        try {
            File folder = new File(path);
            if (folder.exists()) {
                Desktop.getDesktop().open(folder);
            } else {
                showError("Folder Not Found", "Folder does not exist", path);
            }
        } catch (IOException e) {
            showError("Error", "Cannot open folder", e.getMessage());
        }
    }

    private String formatTimeAgo(long milliseconds) {
        long seconds = milliseconds / 1000;
        if (seconds < 60) return seconds + " giây trước";
        long minutes = seconds / 60;
        if (minutes < 60) return minutes + " phút trước";
        long hours = minutes / 60;
        if (hours < 24) return hours + " giờ trước";
        long days = hours / 24;
        return days + " ngày trước";
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.2f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private void showError(String title, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        alert.showAndWait();
    }

    private void showInfo(String title, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        alert.showAndWait();
    }

    private void showWarning(String title, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        alert.showAndWait();
    }

    // ===================== Table Model Classes =====================

    public static class PeerTableModel {
        private final String ipPort;
        private final String name;
        private final String lastSeen;
        private final String status;

        public PeerTableModel(String ipPort, String name, String lastSeen, String status) {
            this.ipPort = ipPort;
            this.name = name;
            this.lastSeen = lastSeen;
            this.status = status;
        }

        public String getIpPort() { return ipPort; }
        public String getName() { return name; }
        public String getLastSeen() { return lastSeen; }
        public String getStatus() { return status; }
    }

    public static class TransferTableModel {
        private final String fileName;
        private final String peer;
        private final String progress;
        private final String status;
        private final String speed;

        public TransferTableModel(String fileName, String peer, String progress, String status, String speed) {
            this.fileName = fileName;
            this.peer = peer;
            this.progress = progress;
            this.status = status;
            this.speed = speed;
        }

        public String getFileName() { return fileName; }
        public String getPeer() { return peer; }
        public String getProgress() { return progress; }
        public String getStatus() { return status; }
        public String getSpeed() { return speed; }
    }

    public static class ReceivedFileTableModel {
        private final String fileName;
        private final String aiLabel;
        private final String aiConfidence;
        private final String aiSummary;
        private final String fileSize;
        private final String receivedDate;
        private final String status;
        private final String filePath;

        public ReceivedFileTableModel(String fileName,
                                      String aiLabel,
                                      String aiConfidence,
                                      String aiSummary,
                                      String fileSize,
                                      String receivedDate,
                                      String status,
                                      String filePath) {
            this.fileName = fileName;
            this.aiLabel = aiLabel;
            this.aiConfidence = aiConfidence;
            this.aiSummary = aiSummary;
            this.fileSize = fileSize;
            this.receivedDate = receivedDate;
            this.status = status;
            this.filePath = filePath;
        }

        public String getFileName() { return fileName; }
        public String getAiLabel() { return aiLabel; }
        public String getAiConfidence() { return aiConfidence; }
        public String getAiSummary() { return aiSummary; }
        public String getFileSize() { return fileSize; }
        public String getReceivedDate() { return receivedDate; }
        public String getStatus() { return status; }
        public String getFilePath() { return filePath; }
    }
}
