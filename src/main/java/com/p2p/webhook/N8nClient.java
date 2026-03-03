package com.p2p.webhook;

import com.p2p.model.AiClassificationResult;

import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.TimeUnit;

import com.p2p.config.AppConfig;
import com.p2p.model.FileInfo;
import com.p2p.model.SecurityResult;
import com.p2p.model.WebhookPayload;
import com.p2p.util.JsonUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * HTTP client for N8n webhooks
 */
public class N8nClient {
    private static final Logger logger = LogManager.getLogger(N8nClient.class);
    private static final Tika TIKA = new Tika();
    private static final long MAX_TEXT_FILE_SIZE = 10 * 1024 * 1024; // 10MB for text extraction
    private final String webhookUrl;
    private final boolean retryEnabled;
    private final int maxAttempts;
    private final String analysisWebhookUrl;


    public N8nClient() {
        AppConfig config = AppConfig.getInstance();
        this.webhookUrl = config.getN8nWebhookUrl();
        this.retryEnabled = config.isN8nWebhookRetryEnabled();
        this.maxAttempts = config.getN8nWebhookMaxAttempts();
        this.analysisWebhookUrl = config.getN8nAnalysisWebhookUrl();
    }

    /**
     * Send webhook notification
     */
    public void sendWebhook(File file, FileInfo fileInfo, SecurityResult securityResult, String filePath, AiClassificationResult aiResult) {
        if (webhookUrl == null || webhookUrl.isEmpty()) {
            logger.debug("N8n webhook URL not configured, skipping");
            return;
        }

        CompletableFuture.runAsync(() -> {
            try {
                WebhookPayload payload = new WebhookPayload(fileInfo, securityResult, filePath, aiResult);
                payload.setNotifyEmail(AppConfig.getInstance().getNotifyEmail());
                if (securityResult != null && securityResult.isSafe()) {
                    String text = extractTextForWorkflow2(file, fileInfo != null ? fileInfo.getMimeType() : null);
                    if (text != null && !text.isBlank()) {
                        payload.setEncoding("text");
                        payload.setContent(text);
                    } else {
                        payload.setEncoding("none");
                    }
                } else {
                    payload.setEncoding("none");
                }

                sendWebhookWithRetry(payload);
            } catch (Exception e) {
                logger.error("Error sending webhook", e);
            }
        });
    }

    /**
     * Send webhook with retry mechanism
     */
    private void sendWebhookWithRetry(WebhookPayload payload) {
        int attempts = 0;
        long backoffMs = 100; // Start with 100ms

        while (attempts < maxAttempts) {
            attempts++;
            try {
                if (sendWebhookRequest(payload)) {
                    logger.info("Webhook sent successfully to N8n");
                    return;
                }
            } catch (Exception e) {
                logger.warn("Webhook attempt {} failed: {}", attempts, e.getMessage());
            }

            if (attempts < maxAttempts && retryEnabled) {
                try {
                    Thread.sleep(backoffMs);
                    backoffMs *= 2; // Exponential backoff
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }

        logger.error("Failed to send webhook after {} attempts", maxAttempts);
    }

    /**
     * Send file content to N8n for analysis and labeling
     * @param file The file to analyze
     * @param analysisWebhookUrl Optional custom webhook URL for analysis (if null, uses default + /analyze)
     * @return CompletableFuture with analysis result (label)
     */
    public CompletableFuture<String> sendFileForAnalysis(File file, String analysisWebhookUrl) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                // Determine webhook URL
                String url = analysisWebhookUrl;
                if (url == null || url.isEmpty()) {
                    // Use default webhook URL but change path to /analyze
                    String defaultUrl = webhookUrl;
                    if (defaultUrl.contains("/webhook/")) {
                        url = defaultUrl.replace("/webhook/file-received", "/webhook/analyze-file");
                    } else {
                        url = defaultUrl + "/analyze-file";
                    }
                }

                // Get MIME type
                String mimeType = java.nio.file.Files.probeContentType(file.toPath());
                if (mimeType == null) {
                    mimeType = TIKA.detect(file);
                }
                
                // Extract text content for AI to read and summarize
                String textContent = null;
                String base64Content = null;
                
                // Try to extract text from file (for PDF, DOCX, TXT, etc.)
                if (file.length() <= MAX_TEXT_FILE_SIZE) {
                    try {
                        if (mimeType != null && (
                            mimeType.contains("pdf") ||
                            mimeType.contains("text") ||
                            mimeType.contains("document") ||
                            mimeType.contains("word") ||
                            mimeType.contains("excel") ||
                            mimeType.contains("spreadsheet") ||
                            file.getName().toLowerCase().endsWith(".pdf") ||
                            file.getName().toLowerCase().endsWith(".txt") ||
                            file.getName().toLowerCase().endsWith(".docx") ||
                            file.getName().toLowerCase().endsWith(".doc") ||
                            file.getName().toLowerCase().endsWith(".csv")
                        )) {
                            // Extract text using Tika
                            textContent = TIKA.parseToString(file);
                            if (textContent != null && textContent.length() > 0) {
                                // Limit text content to 50000 chars to avoid token limits
                                if (textContent.length() > 50000) {
                                    textContent = textContent.substring(0, 50000) + "\n... [truncated]";
                                }
                                logger.info("Extracted {} characters of text from file", textContent.length());
                            }
                        }
                    } catch (TikaException | IOException e) {
                        logger.warn("Could not extract text from file, will use base64: {}", e.getMessage());
                    }
                }
                
                // If text extraction failed or file is too large, use base64 (limited)
                if (textContent == null || textContent.isEmpty()) {
                    if (file.length() <= 5 * 1024 * 1024) { // Only base64 if < 5MB
                        byte[] fileBytes = java.nio.file.Files.readAllBytes(file.toPath());
                        base64Content = java.util.Base64.getEncoder().encodeToString(fileBytes);
                        logger.info("Using base64 encoding for file (size: {} bytes)", file.length());
                    } else {
                        logger.warn("File too large ({} bytes), cannot send content. Only metadata will be sent.", file.length());
                    }
                }

                // Create analysis payload
                java.util.Map<String, Object> payload = new java.util.HashMap<>();
                payload.put("fileName", file.getName());
                payload.put("filePath", file.getAbsolutePath());
                payload.put("fileSize", file.length());
                payload.put("mimeType", mimeType);
                
                String encoding;
                if (textContent != null && !textContent.isEmpty()) {
                    payload.put("content", textContent);
                    encoding = "text";
                } else if (base64Content != null) {
                    payload.put("content", base64Content);
                    encoding = "base64";
                } else {
                    // No content, only metadata
                    payload.put("content", "");
                    encoding = "none";
                }
                payload.put("encoding", encoding);
                
                payload.put("timestamp", System.currentTimeMillis() / 1000);

                // Send request
                String json = JsonUtil.toJson(payload);
                String response = sendAnalysisRequest(url, json);

                // Parse response to extract label and details
                if (response != null && !response.isEmpty()) {
                    try {
                        java.util.Map<String, Object> responseMap = JsonUtil.fromJsonToMap(response);
                        if (responseMap != null) {
                            // Return formatted string with category and details
                            String category = (String) responseMap.getOrDefault("category", "unknown");
                            String label = (String) responseMap.getOrDefault("label", category);
                            String summary = (String) responseMap.getOrDefault("summary", "");
                            
                            // Add details based on category
                            StringBuilder result = new StringBuilder(label);
                            
                            if ("schedule".equals(category)) {
                                Object eventsCount = responseMap.get("eventsCount");
                                if (eventsCount != null) {
                                    result.append(" (").append(eventsCount).append(" events)");
                                }
                            } else if ("task_notification".equals(category)) {
                                result.append(" (task)");
                            } else if ("document".equals(category)) {
                                if (summary != null && !summary.isEmpty()) {
                                    // Truncate summary if too long
                                    String shortSummary = summary.length() > 100 ? summary.substring(0, 100) + "..." : summary;
                                    result.append(" - ").append(shortSummary);
                                } else {
                                    result.append(" (summarized)");
                                }
                            } else if ("unknown".equals(category)) {
                                result.append(" (needs review)");
                            }
                            
                            return result.toString();
                        }
                    } catch (Exception e) {
                        logger.warn("Could not parse analysis response", e);
                    }
                }

                return "unknown";
            } catch (Exception e) {
                logger.error("Error sending file for analysis", e);
                return "error";
            }
        });
    }

    /**
     * Send HTTP POST request for file analysis
     */
    private String sendAnalysisRequest(String url, String json) throws IOException {
        URL urlObj = new URL(url);
        HttpURLConnection connection = (HttpURLConnection) urlObj.openConnection();
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setDoOutput(true);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(30000); // Longer timeout for analysis

        try {
            // Send request
            try (OutputStream os = connection.getOutputStream()) {
                byte[] input = json.getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }

            // Read response
            int responseCode = connection.getResponseCode();
            if (responseCode >= 200 && responseCode < 300) {
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    return response.toString();
                }
            } else {
                logger.warn("Analysis webhook returned error code: {}", responseCode);
                return null;
            }
        } finally {
            connection.disconnect();
        }
    }

    /**
     * Send HTTP POST request to webhook URL
     */
    private boolean sendWebhookRequest(WebhookPayload payload) throws IOException {
        URL url = new URL(webhookUrl);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setDoOutput(true);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(10000);

        try {
            // Convert payload to JSON
            String json = JsonUtil.toJson(payload);

            // Send request
            try (OutputStream os = connection.getOutputStream()) {
                byte[] input = json.getBytes(StandardCharsets.UTF_8);
                os.write(input, 0, input.length);
            }

            // Check response
            int responseCode = connection.getResponseCode();
            if (responseCode >= 200 && responseCode < 300) {
                logger.debug("Webhook response: {}", responseCode);
                return true;
            } else {
                logger.warn("Webhook returned error code: {}", responseCode);
                // Try to read error response body
                try {
                    java.io.InputStream errorStream = connection.getErrorStream();
                    if (errorStream != null) {
                        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                                new java.io.InputStreamReader(errorStream, StandardCharsets.UTF_8))) {
                            StringBuilder responseBody = new StringBuilder();
                            String line;
                            while ((line = reader.readLine()) != null) {
                                responseBody.append(line);
                            }
                            if (responseBody.length() > 0) {
                                logger.warn("N8n error response: {}", responseBody.toString());
                            }
                        }
                    }
                } catch (Exception e) {
                    logger.debug("Could not read error response body", e);
                }
                return false;
            }
        } finally {
            connection.disconnect();
        }
    }

    public CompletableFuture<AiClassificationResult> analyzeFile(File file) {
        return analyzeFile(file, null);
    }

    public CompletableFuture<AiClassificationResult> analyzeFile(File file, String overrideUrl) {
        return CompletableFuture.supplyAsync(() -> {
            String url = (overrideUrl != null && !overrideUrl.isEmpty()) ? overrideUrl : analysisWebhookUrl;
            if (url == null || url.isEmpty()) return null;

            try {
                String mimeType = null;
                try {
                    mimeType = TIKA.detect(file);
                } catch (Exception ignore) {}

                String textContent = "";
                if (file.length() <= MAX_TEXT_FILE_SIZE) {
                    try {
                        String parsed = TIKA.parseToString(file);
                        if (parsed != null) {
                            parsed = parsed.trim();
                            if (parsed.length() > 50000) parsed = parsed.substring(0, 50000) + "\n... [truncated]";
                            textContent = parsed;
                        }
                    } catch (TikaException | IOException e) {
                        logger.warn("AI analyze: cannot extract text, fallback to base64/metadata: {}", e.getMessage());
                    }
                }

                String encoding = "text";
                String content = textContent;

                // fallback: if no text, try small base64
                if (content == null || content.isEmpty()) {
                    encoding = "base64";
                    if (file.length() <= 2 * 1024 * 1024) { // 2MB
                        byte[] bytes = Files.readAllBytes(file.toPath());
                        content = Base64.getEncoder().encodeToString(bytes);
                    } else {
                        encoding = "none";
                        content = "";
                    }
                }

                Map<String, Object> payload = new HashMap<>();
                payload.put("fileName", file.getName());
                payload.put("filePath", file.getAbsolutePath());
                payload.put("fileSize", file.length());
                payload.put("mimeType", mimeType);
                payload.put("encoding", encoding);
                payload.put("content", content);
                payload.put("timestamp", System.currentTimeMillis() / 1000);

                String json = JsonUtil.toJson(payload);
                String response = sendAnalysisRequest(url, json);
                if (response == null || response.isEmpty()) return null;

                return parseAiResult(response);

            } catch (Exception e) {
                logger.warn("AI analyze failed: {}", e.getMessage());
                return null;
            }
        });
    }

    private AiClassificationResult parseAiResult(String responseJson) {
        Map<String, Object> map = JsonUtil.fromJsonToMap(responseJson);
        if (map == null) return null;

        // allow nested "data"
        Object dataObj = map.get("data");
        if (dataObj instanceof Map) {
            //noinspection unchecked
            map = (Map<String, Object>) dataObj;
        }

        AiClassificationResult r = new AiClassificationResult();

        Object label = map.get("label");
        if (label == null) label = map.get("class");
        if (label == null) label = map.get("intent");
        r.setLabel(label != null ? String.valueOf(label) : null);

        Object category = map.get("category");
        r.setCategory(category != null ? String.valueOf(category) : null);

        Object confidence = map.get("confidence");
        if (confidence instanceof Number) {
            r.setConfidence(((Number) confidence).doubleValue());
        } else if (confidence != null) {
            try { r.setConfidence(Double.parseDouble(String.valueOf(confidence))); } catch (Exception ignore) {}
        }

        Object summary = map.get("summary");
        r.setSummary(summary != null ? String.valueOf(summary) : "");

        Object tags = map.get("tags");
        List<String> tagList = new ArrayList<>();
        if (tags instanceof List) {
            //noinspection unchecked
            for (Object t : (List<Object>) tags) tagList.add(String.valueOf(t));
        } else if (tags != null) {
            // string "a,b,c"
            String s = String.valueOf(tags).trim();
            if (!s.isEmpty()) {
                for (String part : s.split(",")) {
                    String p = part.trim();
                    if (!p.isEmpty()) tagList.add(p);
                }
            }
        }
        r.setTags(tagList);

        Object extracted = map.get("extracted");
        if (extracted instanceof Map) {
            //noinspection unchecked
            r.setExtracted((Map<String, Object>) extracted);
        }

        return r;
    }

    private String extractTextForWorkflow2(File file, String mimeTypeHint) {
        try {
            if (file == null || !file.exists()) return null;
            if (file.length() <= 0) return null;
            if (file.length() > MAX_TEXT_FILE_SIZE) return null;

            String mime = mimeTypeHint;
            if (mime == null || mime.isBlank()) {
                mime = TIKA.detect(file);
            }
            mime = (mime == null) ? "" : mime.toLowerCase();

            boolean maybeText =
                    mime.contains("text") ||
                            mime.contains("pdf") ||
                            mime.contains("word") ||
                            mime.contains("document") ||
                            mime.contains("json") ||
                            mime.contains("xml") ||
                            mime.contains("csv") ||
                            mime.contains("spreadsheet");

            // If not a likely-text document, skip text extraction
            if (!maybeText) return null;

            String text = TIKA.parseToString(file);
            if (text == null) return null;

            text = text.trim();
            if (text.isEmpty()) return null;

            final int LIMIT = 12000; // keep webhook small
            if (text.length() > LIMIT) {
                text = text.substring(0, LIMIT) + "\n...[truncated]";
            }
            return text;
        } catch (Exception e) {
            logger.debug("Cannot extract text for Workflow2: {}", e.getMessage());
            return null;
        }
    }
}
