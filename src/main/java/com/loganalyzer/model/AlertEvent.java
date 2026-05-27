package com.loganalyzer.model;

public class AlertEvent {
    private final String timestamp;
    private final String transactionId;
    private final double durationSeconds;
    private final String level;

    public AlertEvent(String timestamp, String transactionId, double durationSeconds, String level) {
        this.timestamp = timestamp;
        this.transactionId = transactionId;
        this.durationSeconds = durationSeconds;
        this.level = level;
    }

    public String getTimestamp() { return timestamp; }
    public String getTransactionId() { return transactionId; }
    public double getDurationSeconds() { return durationSeconds; }
    public String getLevel() { return level; }
}
