package com.p2p.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WebhookPayload {
    private String fileName;
    private String filePath;
    private long fileSize;
    private String extension;
    private String mimeType;
    private String checksum;
    private String notifyEmail;

    // Option B: Java attaches extracted text so Workflow 2 can run AI
    private String encoding; // "text" or "none"
    private String content;  // extracted text (trimmed)

    private SecurityInfo security;
    private AiInfo ai;

    private long timestamp; // Unix timestamp (seconds)

    public static class SecurityInfo {
        private String status;   // safe/quarantined/blocked...
        private String verdict;  // SAFE/MEDIUM/HIGH/CRITICAL
        private String message;

        public SecurityInfo() {}

        public SecurityInfo(SecurityResult securityResult) {
            if (securityResult == null) return;

            this.status = securityResult.isQuarantined()
                    ? "quarantined"
                    : (securityResult.isSafe() ? "safe" : "blocked");
            this.verdict = securityResult.getVerdict() != null ? securityResult.getVerdict().name() : null;
            this.message = securityResult.getMessage();
        }

        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }

        public String getVerdict() { return verdict; }
        public void setVerdict(String verdict) { this.verdict = verdict; }

        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }

    public static class AiInfo {
        private String label;
        private String category;
        private Double confidence;
        private String summary;
        private List<String> tags;
        private Map<String, Object> extracted;

        public AiInfo() {}

        public AiInfo(AiClassificationResult aiResult) {
            if (aiResult == null) return;
            this.label = aiResult.getLabel();
            this.category = aiResult.getCategory();
            this.confidence = aiResult.getConfidence();
            this.summary = aiResult.getSummary();
            this.tags = aiResult.getTags();
            this.extracted = aiResult.getExtracted();
        }

        public String getLabel() { return label; }
        public void setLabel(String label) { this.label = label; }

        public String getCategory() { return category; }
        public void setCategory(String category) { this.category = category; }

        public Double getConfidence() { return confidence; }
        public void setConfidence(Double confidence) { this.confidence = confidence; }

        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }

        public List<String> getTags() { return tags; }
        public void setTags(List<String> tags) { this.tags = tags; }

        public Map<String, Object> getExtracted() { return extracted; }
        public void setExtracted(Map<String, Object> extracted) { this.extracted = extracted; }
    }

    public WebhookPayload() {
        this.timestamp = System.currentTimeMillis() / 1000;
    }

    public WebhookPayload(FileInfo fileInfo, SecurityResult securityResult, String filePath) {
        this(fileInfo, securityResult, filePath, null);
    }

    public WebhookPayload(FileInfo fileInfo, SecurityResult securityResult, String filePath, AiClassificationResult aiResult) {
        if (fileInfo != null) {
            this.fileName = fileInfo.getFileName();
            this.fileSize = fileInfo.getFileSize();
            this.extension = fileInfo.getExtension();
            this.mimeType = fileInfo.getMimeType();
            this.checksum = fileInfo.getChecksum();
        }
        this.filePath = filePath;
        this.security = new SecurityInfo(securityResult);
        if (aiResult != null) this.ai = new AiInfo(aiResult);
        this.timestamp = System.currentTimeMillis() / 1000;
    }

    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }

    public long getFileSize() { return fileSize; }
    public void setFileSize(long fileSize) { this.fileSize = fileSize; }

    public String getExtension() { return extension; }
    public void setExtension(String extension) { this.extension = extension; }

    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }

    public String getChecksum() { return checksum; }
    public void setChecksum(String checksum) { this.checksum = checksum; }

    public String getNotifyEmail() { return notifyEmail; }
    public void setNotifyEmail(String notifyEmail) { this.notifyEmail = notifyEmail; }

    public String getEncoding() { return encoding; }
    public void setEncoding(String encoding) { this.encoding = encoding; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public SecurityInfo getSecurity() { return security; }
    public void setSecurity(SecurityInfo security) { this.security = security; }

    public AiInfo getAi() { return ai; }
    public void setAi(AiInfo ai) { this.ai = ai; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    /**
     * Convenience map (still used in some debugging)
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("fileName", fileName);
        map.put("filePath", filePath);
        map.put("fileSize", fileSize);
        map.put("extension", extension);
        map.put("mimeType", mimeType);
        map.put("checksum", checksum);
        map.put("timestamp", timestamp);
        map.put("notifyEmail", notifyEmail);
        map.put("encoding", encoding);
        map.put("content", content);

        Map<String, Object> securityMap = new HashMap<>();
        if (security != null) {
            securityMap.put("status", security.getStatus());
            securityMap.put("verdict", security.getVerdict());
            securityMap.put("message", security.getMessage());
        }
        map.put("security", securityMap);

        Map<String, Object> aiMap = new HashMap<>();
        if (ai != null) {
            aiMap.put("label", ai.getLabel());
            aiMap.put("category", ai.getCategory());
            aiMap.put("confidence", ai.getConfidence());
            aiMap.put("summary", ai.getSummary());
            aiMap.put("tags", ai.getTags());
            aiMap.put("extracted", ai.getExtracted());
        }
        map.put("ai", aiMap);

        return map;
    }
}
