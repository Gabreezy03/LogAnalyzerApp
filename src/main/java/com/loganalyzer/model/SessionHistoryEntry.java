package com.loganalyzer.model;

public class SessionHistoryEntry {
    private final String filePath;
    private final String analyzedAt;
    private final int transactionCount;

    public SessionHistoryEntry(String filePath, String analyzedAt, int transactionCount) {
        this.filePath = filePath;
        this.analyzedAt = analyzedAt;
        this.transactionCount = transactionCount;
    }

    public String getFilePath() { return filePath; }
    public String getAnalyzedAt() { return analyzedAt; }
    public int getTransactionCount() { return transactionCount; }

    @Override
    public String toString() {
        return filePath + " (" + transactionCount + " tx, " + analyzedAt + ")";
    }
}
