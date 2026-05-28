package com.loganalyzer.model;

import java.io.File;
import java.util.*;

public class AnalysisResult {

    // ── Error / Warning entry (for the dashboard error log table) ─────────────
    public static class ErrorEntry {
        public final long   lineNumber;   // 1-based line number in the source file
        public final String timestamp;   // "HH:mm:ss" extracted from the log line
        public final String level;       // "ERROR" or "WARN"
        public final String message;     // first ~150 chars of the rest of the line

        public ErrorEntry(long lineNumber, String timestamp, String level, String message) {
            this.lineNumber = lineNumber;
            this.timestamp  = timestamp;
            this.level      = level;
            this.message    = message;
        }
    }

    public final List<TransactionResult> transactions;
    public final int unmatchedCount;
    public final double avgSeconds;
    public final double minSeconds;
    public final double maxSeconds;
    public final Map<String, Long> thresholdCounts;
    public final double p50;
    public final double p90;
    public final double p95;
    public final double p99;
    public final double stdDevSeconds;
    public final Map<Integer, Long> hourlyTransactionCounts;
    public final List<long[]> ratePerMinute;
    public final List<TransactionResult> anomalies;
    public final List<String> duplicateIds;

    // ── New fields ─────────────────────────────────────────────────────────────
    /** Number of lines whose log level is ERROR */
    public final int errorLineCount;
    /** Number of lines whose log level is WARN / WARNING */
    public final int warnLineCount;
    /** The source file that was analysed (may be null if not applicable) */
    public final File sourceFile;
    /** Hostname of the machine running the analyser */
    public final String serverName;
    /** ERROR-line count bucketed by hour-of-day (key = 0-23) */
    public final Map<Integer, Long> hourlyErrorCounts;
    /** Up to 500 captured ERROR/WARN entries for the dashboard error log */
    public final List<ErrorEntry> errorEntries;
    /** Total number of lines read from the source file */
    public final long totalLinesRead;

    // ── Full constructor ───────────────────────────────────────────────────────
    public AnalysisResult(List<TransactionResult> transactions,
                          int unmatchedCount,
                          double avgSeconds,
                          double minSeconds,
                          double maxSeconds,
                          Map<String, Long> thresholdCounts,
                          double p50,
                          double p90,
                          double p95,
                          double p99,
                          double stdDevSeconds,
                          Map<Integer, Long> hourlyTransactionCounts,
                          List<long[]> ratePerMinute,
                          List<TransactionResult> anomalies,
                          List<String> duplicateIds,
                          int errorLineCount,
                          int warnLineCount,
                          File sourceFile,
                          String serverName,
                          Map<Integer, Long> hourlyErrorCounts,
                          List<ErrorEntry> errorEntries,
                          long totalLinesRead) {
        this.transactions = transactions;
        this.unmatchedCount = unmatchedCount;
        this.avgSeconds = avgSeconds;
        this.minSeconds = minSeconds;
        this.maxSeconds = maxSeconds;
        this.thresholdCounts = thresholdCounts;
        this.p50 = p50;
        this.p90 = p90;
        this.p95 = p95;
        this.p99 = p99;
        this.stdDevSeconds = stdDevSeconds;
        this.hourlyTransactionCounts = hourlyTransactionCounts;
        this.ratePerMinute = ratePerMinute;
        this.anomalies = anomalies;
        this.duplicateIds = duplicateIds;
        this.errorLineCount = errorLineCount;
        this.warnLineCount = warnLineCount;
        this.sourceFile = sourceFile;
        this.serverName = serverName;
        this.hourlyErrorCounts = hourlyErrorCounts != null ? hourlyErrorCounts : Collections.emptyMap();
        this.errorEntries      = errorEntries      != null ? Collections.unmodifiableList(errorEntries) : Collections.emptyList();
        this.totalLinesRead    = totalLinesRead;
    }

    /** Legacy 15-arg constructor — keeps all existing call-sites compiling unchanged. */
    public AnalysisResult(List<TransactionResult> transactions,
                          int unmatchedCount,
                          double avgSeconds,
                          double minSeconds,
                          double maxSeconds,
                          Map<String, Long> thresholdCounts,
                          double p50,
                          double p90,
                          double p95,
                          double p99,
                          double stdDevSeconds,
                          Map<Integer, Long> hourlyTransactionCounts,
                          List<long[]> ratePerMinute,
                          List<TransactionResult> anomalies,
                          List<String> duplicateIds) {
        this(transactions, unmatchedCount, avgSeconds, minSeconds, maxSeconds,
             thresholdCounts, p50, p90, p95, p99, stdDevSeconds,
             hourlyTransactionCounts, ratePerMinute, anomalies, duplicateIds,
             0, 0, null, resolveHostname(), Collections.emptyMap(), Collections.emptyList(), 0L);
    }

    public static AnalysisResult empty() {
        return new AnalysisResult(
                Collections.emptyList(), 0,
                0.0, 0.0, 0.0,
                Collections.emptyMap(),
                0.0, 0.0, 0.0, 0.0, 0.0,
                Collections.emptyMap(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList()
        );
    }

    private static String resolveHostname() {
        try { return java.net.InetAddress.getLocalHost().getHostName(); }
        catch (Exception e) { return System.getenv().getOrDefault("COMPUTERNAME", "Unknown"); }
    }

    // ── Getters (backward compat) ──────────────────────────────────────────────
    public List<TransactionResult> getTransactions()              { return transactions; }
    public int getUnmatchedCount()                                { return unmatchedCount; }
    public double getAvgSeconds()                                 { return avgSeconds; }
    public double getMinSeconds()                                 { return minSeconds; }
    public double getMaxSeconds()                                 { return maxSeconds; }
    public Map<String, Long> getThresholdCounts()                 { return thresholdCounts; }
    public double getP50()                                        { return p50; }
    public double getP90()                                        { return p90; }
    public double getP95()                                        { return p95; }
    public double getP99()                                        { return p99; }
    public double getStdDevSeconds()                              { return stdDevSeconds; }
    public Map<Integer, Long> getHourlyTransactionCounts()        { return hourlyTransactionCounts; }
    public List<long[]> getRatePerMinute()                        { return ratePerMinute; }
    public List<TransactionResult> getAnomalies()                 { return anomalies; }
    public List<String> getDuplicateIds()                         { return duplicateIds; }
    public int getErrorLineCount()                                { return errorLineCount; }
    public int getWarnLineCount()                                 { return warnLineCount; }
    public File getSourceFile()                                   { return sourceFile; }
    public String getServerName()                                 { return serverName; }
    public Map<Integer, Long> getHourlyErrorCounts()              { return hourlyErrorCounts; }
    public List<ErrorEntry>   getErrorEntries()                   { return errorEntries; }
    public long               getTotalLinesRead()                 { return totalLinesRead; }
}
