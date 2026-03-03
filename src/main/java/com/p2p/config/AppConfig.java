package com.p2p.config;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Singleton configuration loader
 * - Load base config from resources/application.properties
 * - Load user overrides from ~/.p2p/config.properties (for UI settings, no DB)
 */
public class AppConfig {
    private static final Logger logger = LogManager.getLogger(AppConfig.class);
    private static AppConfig instance;

    private Properties properties;

    // user overrides
    private final Properties userOverrides = new Properties();
    private final Path userConfigPath = Paths.get(System.getProperty("user.home"), ".p2p", "config.properties");

    private AppConfig() {
        loadProperties();
        loadUserOverrides();
    }

    public static synchronized AppConfig getInstance() {
        if (instance == null) {
            instance = new AppConfig();
        }
        return instance;
    }

    private void loadProperties() {
        properties = new Properties();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (input == null) {
                logger.error("Unable to find application.properties");
                return;
            }
            properties.load(input);
            logger.info("Configuration loaded successfully");
        } catch (Exception e) {
            logger.error("Error loading configuration", e);
        }
    }

    private void loadUserOverrides() {
        try {
            Files.createDirectories(userConfigPath.getParent());
            if (Files.exists(userConfigPath)) {
                try (InputStream in = Files.newInputStream(userConfigPath)) {
                    userOverrides.load(in);
                }
                logger.info("User config loaded: {}", userConfigPath.toAbsolutePath());
            }
        } catch (Exception e) {
            logger.warn("Failed to load user overrides: {}", userConfigPath.toAbsolutePath(), e);
        }
    }

    // ====== NEW (Option 5): save overrides ======
    public synchronized void saveUserOverrides() {
        try {
            Files.createDirectories(userConfigPath.getParent());
            try (OutputStream out = Files.newOutputStream(userConfigPath)) {
                userOverrides.store(out, "P2P user overrides (UI settings)");
            }
            logger.info("User config saved: {}", userConfigPath.toAbsolutePath());
        } catch (IOException e) {
            logger.error("Failed to save user overrides: {}", userConfigPath.toAbsolutePath(), e);
        }
    }

    public Path getUserConfigPath() {
        return userConfigPath;
    }

    // ====== Property getters (override-first) ======
    public String getProperty(String key) {
        String v = userOverrides.getProperty(key);
        if (v != null) return v;
        return properties.getProperty(key);
    }

    public String getProperty(String key, String defaultValue) {
        String v = userOverrides.getProperty(key);
        if (v != null) return v;
        return properties.getProperty(key, defaultValue);
    }

    public int getIntProperty(String key, int defaultValue) {
        String value = getProperty(key); // override-first
        if (value == null) return defaultValue;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            logger.warn("Invalid integer value for key: {}, using default: {}", key, defaultValue);
            return defaultValue;
        }
    }

    public long getLongProperty(String key, long defaultValue) {
        String value = getProperty(key); // override-first
        if (value == null) return defaultValue;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            logger.warn("Invalid long value for key: {}, using default: {}", key, defaultValue);
            return defaultValue;
        }
    }

    public boolean getBooleanProperty(String key, boolean defaultValue) {
        String value = getProperty(key); // override-first
        if (value == null) return defaultValue;
        return Boolean.parseBoolean(value.trim());
    }

    public double getDoubleProperty(String key, double defaultValue) {
        String value = getProperty(key); // override-first
        if (value == null) return defaultValue;
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            logger.warn("Invalid double value for key: {}, using default: {}", key, defaultValue);
            return defaultValue;
        }
    }

    // ====== Network configuration (GIỮ NGUYÊN như bạn) ======
    public int getUdpServerPort() { return getIntProperty("udp.server.port", 9876); }
    public int getPeerDiscoveryPort() { return getIntProperty("peer.discovery.port", 9875); }
    public boolean isPeerDiscoveryEnabled() { return getBooleanProperty("peer.discovery.enabled", true); }
    public long getPeerOfflineTimeoutMs() { return getLongProperty("peer.offline.timeout.ms", 5000L); }
    public long getPeerRemoveTimeoutMs() { return getLongProperty("peer.remove.timeout.ms", 10000L); }
    public int getPeerCleanupIntervalSeconds() { return getIntProperty("peer.cleanup.interval.seconds", 1); }

    // ====== Transfer configuration (GIỮ NGUYÊN) ======
    public int getChunkSize() { return getIntProperty("transfer.chunk.size", 8192); }
    public long getTransferTimeout() { return getLongProperty("transfer.timeout", 60000); }
    public int getMaxRetries() { return getIntProperty("transfer.max.retries", 3); }

    // ====== Storage configuration (GIỮ NGUYÊN) ======
    public String getStorageBasePath() {
        return getProperty("storage.base.path", "../shared-storage");
    }

    public String getStorageIncomingPath() {
        String path = getProperty("storage.incoming.path");
        if (path == null) return getStorageBasePath() + "/incoming";
        return path.replace("${storage.base.path}", getStorageBasePath());
    }

    public String getStorageOrganizedPath() {
        String path = getProperty("storage.organized.path");
        if (path == null) return getStorageBasePath() + "/organized";
        return path.replace("${storage.base.path}", getStorageBasePath());
    }

    public String getStorageQuarantinePath() {
        String path = getProperty("storage.quarantine.path");
        if (path == null) return getStorageBasePath() + "/quarantine";
        return path.replace("${storage.base.path}", getStorageBasePath());
    }

    public String getStorageTempPath() {
        String path = getProperty("storage.temp.path");
        if (path == null) return getStorageBasePath() + "/temp";
        return path.replace("${storage.base.path}", getStorageBasePath());
    }

    // ====== Security configuration (GIỮ NGUYÊN chữ ký) ======
    public boolean isMimeDetectionEnabled() {
        return getBooleanProperty("security.mime.detection.enabled", true);
    }

    public boolean isStrictMode() {
        return getBooleanProperty("security.strict.mode", true);
    }

    public boolean isAutoQuarantine() {
        return getBooleanProperty("security.auto.quarantine", true);
    }

    // QUAN TRỌNG: giữ nguyên trả về String[]
    public String[] getBlockedMimes() {
        String mimes = getProperty("security.blocked.mimes", "");
        if (mimes == null || mimes.trim().isEmpty()) return new String[0];
        return mimes.split(",");
    }

    public long getMaxFileSize() {
        return getLongProperty("security.max.file.size", 104857600); // 100MB
    }

    // ====== N8n configuration (GIỮ NGUYÊN) ======
    public String getN8nWebhookUrl() {
        return getProperty("n8n.webhook.url", "http://localhost:5678/webhook/file-received");
    }

    public boolean isN8nWebhookRetryEnabled() {
        return getBooleanProperty("n8n.webhook.retry.enabled", true);
    }

    public int getN8nWebhookMaxAttempts() {
        return getIntProperty("n8n.webhook.retry.max.attempts", 3);
    }

    // ====== AI / Analysis configuration (GIỮ NGUYÊN) ======
    public boolean isAiEnabled() {
        return getBooleanProperty("ai.enabled", true);
    }

    public String getN8nAnalysisWebhookUrl() {
        return getProperty("n8n.webhook.analysis.url", "http://localhost:5678/webhook/analyze-file");
    }

    public long getAiAnalysisTimeoutMs() {
        return getLongProperty("ai.analysis.timeout.ms", 15000); // 15s
    }

    public double getAiMinConfidence() {
        return getDoubleProperty("ai.min.confidence", 0.55);
    }

    public boolean isAiOrganizeEnabled() {
        return getBooleanProperty("ai.organize.enabled", true);
    }

    public boolean isAiWriteSidecarEnabled() {
        return getBooleanProperty("ai.sidecar.enabled", true);
    }

    // ====== NEW (Option 5): notify email (UI) ======
    public String getNotifyEmail() {
        return getProperty("notify.email", "").trim();
    }

    public void setNotifyEmail(String email) {
        String v = email == null ? "" : email.trim();
        if (v.isEmpty()) userOverrides.remove("notify.email");
        else userOverrides.setProperty("notify.email", v);
    }
}
