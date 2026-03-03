package com.p2p.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class AiClassificationResult {
    private String label;
    private String category;
    private Double confidence;
    private String summary;
    private List<String> tags;
    private Map<String, Object> extracted;

    public AiClassificationResult() {
        this.tags = new ArrayList<>();
    }

    public AiClassificationResult(String label, Double confidence) {
        this();
        this.label = label;
        this.confidence = confidence;
    }

    public String getLabel() { return label; }
    public void setLabel(String label) { this.label = label; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }

    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }

    public List<String> getTags() {
        if (tags == null) return Collections.emptyList();
        return tags;
    }
    public void setTags(List<String> tags) { this.tags = tags; }

    public Map<String, Object> getExtracted() { return extracted; }
    public void setExtracted(Map<String, Object> extracted) { this.extracted = extracted; }

    public boolean hasUsableLabel(double minConfidence) {
        if (label == null || label.trim().isEmpty()) return false;
        if (confidence == null) return true; // accept if not provided
        return confidence >= minConfidence;
    }

    @Override
    public String toString() {
        String conf = (confidence == null) ? "n/a" : String.format("%.2f", confidence);
        return "AiClassificationResult{label='" + label + "', confidence=" + conf + ", tags=" + getTags() + "}";
    }
}
