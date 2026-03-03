package com.p2p.model;


public class SecurityResult {
    public enum Verdict {
        SAFE,
        MEDIUM,
        HIGH,
        CRITICAL
    }

    private Verdict verdict;
    private String expectedMime;
    private String actualMime;
    private String extension;
    private String message;
    private boolean quarantined;
    private String reason;

    public SecurityResult() {
        this.verdict = Verdict.SAFE;
        this.quarantined = false;
    }

    public SecurityResult(Verdict verdict, String expectedMime, String actualMime, String extension) {
        this.verdict = verdict;
        this.expectedMime = expectedMime;
        this.actualMime = actualMime;
        this.extension = extension;
        this.quarantined = false;
        generateMessage();
    }

    private void generateMessage() {
        if (verdict == Verdict.SAFE) {
            this.message = "File is safe. MIME type matches extension.";
        } else if (verdict == Verdict.MEDIUM) {
            this.message = "Minor MIME type mismatch detected but acceptable.";
        } else if (verdict == Verdict.HIGH) {
            this.message = "Suspicious MIME type mismatch detected.";
        } else {
            this.message = "CRITICAL: Dangerous file detected with fake extension! " +
                    "Expected: " + expectedMime + ", Actual: " + actualMime;
        }
    }

    public Verdict getVerdict() {
        return verdict;
    }

    public void setVerdict(Verdict verdict) {
        this.verdict = verdict;
        generateMessage();
    }

    public String getExpectedMime() {
        return expectedMime;
    }

    public void setExpectedMime(String expectedMime) {
        this.expectedMime = expectedMime;
        generateMessage();
    }

    public String getActualMime() {
        return actualMime;
    }

    public void setActualMime(String actualMime) {
        this.actualMime = actualMime;
        generateMessage();
    }

    public String getExtension() {
        return extension;
    }

    public void setExtension(String extension) {
        this.extension = extension;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public boolean isQuarantined() {
        return quarantined;
    }

    public void setQuarantined(boolean quarantined) {
        this.quarantined = quarantined;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public boolean isSafe() {
        return verdict == Verdict.SAFE || verdict == Verdict.MEDIUM;
    }

    @Override
    public String toString() {
        return "SecurityResult{" +
                "verdict=" + verdict +
                ", expectedMime='" + expectedMime + '\'' +
                ", actualMime='" + actualMime + '\'' +
                ", extension='" + extension + '\'' +
                ", message='" + message + '\'' +
                ", quarantined=" + quarantined +
                ", reason='" + reason + '\'' +
                '}';
    }
}

