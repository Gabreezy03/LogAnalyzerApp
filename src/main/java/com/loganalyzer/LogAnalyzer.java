package com.loganalyzer;

import com.loganalyzer.core.ThresholdConfig;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.TransactionResult;
import com.loganalyzer.util.StatisticsUtil;

import java.io.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LogAnalyzer {

    @FunctionalInterface
    public interface ProgressCallback {
        void onProgress(int percent);
    }

    // Holds running state for incremental / live reads
    public static class IncrementalState {
        public long byteOffset = 0;
        public final Map<String, LocalTime> pendingStarts = new LinkedHashMap<>();
        public final Map<String, String> pendingStartStrings = new LinkedHashMap<>();
        public final List<TransactionResult> allResults = new ArrayList<>();
        public int totalUnmatched = 0;
        public double sum = 0;
        public double minSeconds = Double.MAX_VALUE;
        public double maxSeconds = 0;
        public long[] thresholdExceededCounts;

        // ── New tracking fields ────────────────────────────────────────────────
        public int errorLineCount = 0;
        public int warnLineCount  = 0;
        public final Map<Integer, Long> hourlyErrorCounts = new LinkedHashMap<>();

        public IncrementalState(int thresholdCount) {
            this.thresholdExceededCounts = new long[thresholdCount];
        }

        public IncrementalState() {
            this.thresholdExceededCounts = new long[9]; // default size
        }
    }

    private final ThresholdConfig thresholdConfig;

    private static final Pattern TIMESTAMP_PATTERN = Pattern.compile(
            "(\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+-\\s+INFO\\s+-\\s+(About to process|Finished processing)\\s+-+\\s+<(\\d+)>\\s+-+"
    );

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private volatile boolean cancelled = false;

    public LogAnalyzer() {
        this.thresholdConfig = new ThresholdConfig();
    }

    public LogAnalyzer(ThresholdConfig config) {
        this.thresholdConfig = config;
    }

    public void cancel() {
        cancelled = true;
    }

    // ----------------------------------------------------------------
    // Shared line processor — updates IncrementalState in place
    // ----------------------------------------------------------------
    private static final Pattern LEVEL_PATTERN = Pattern.compile(
            "(\\d{2}):\\d{2}:\\d{2}[.,]\\d+\\s+-\\s+(ERROR|WARN(?:ING)?)\\s+"
    );

    private void processLine(String line, IncrementalState state) {
        // Count ERROR / WARN lines (independently of transaction matching)
        Matcher lvlMatcher = LEVEL_PATTERN.matcher(line);
        if (lvlMatcher.find()) {
            String level = lvlMatcher.group(2);
            int hour;
            try { hour = Integer.parseInt(lvlMatcher.group(1)); } catch (Exception e) { hour = 0; }
            if (level.startsWith("ERROR")) {
                state.errorLineCount++;
                state.hourlyErrorCounts.merge(hour, 1L, Long::sum);
            } else {
                state.warnLineCount++;
            }
        }

        Matcher matcher = TIMESTAMP_PATTERN.matcher(line);
        if (!matcher.find()) return;

        String timestampStr  = matcher.group(1);
        String action        = matcher.group(2);
        String transactionId = matcher.group(3);

        LocalTime timestamp;
        try {
            timestamp = LocalTime.parse(timestampStr, TIME_FORMATTER);
        } catch (Exception e) {
            return;
        }

        if ("About to process".equals(action)) {
            state.pendingStarts.put(transactionId, timestamp);
            state.pendingStartStrings.put(transactionId, timestampStr);

        } else if ("Finished processing".equals(action)) {
            LocalTime startTime    = state.pendingStarts.remove(transactionId);
            String    startTimeStr = state.pendingStartStrings.remove(transactionId);

            if (startTime != null) {
                long nanos = ChronoUnit.NANOS.between(startTime, timestamp);
                if (nanos < 0) nanos += 24L * 60L * 60L * 1_000_000_000L; // midnight rollover
                double durationSeconds = nanos / 1_000_000_000.0;

                state.allResults.add(new TransactionResult(transactionId, durationSeconds, startTimeStr, timestampStr));
                state.sum += durationSeconds;
                if (durationSeconds < state.minSeconds) state.minSeconds = durationSeconds;
                if (durationSeconds > state.maxSeconds) state.maxSeconds = durationSeconds;

                double[] thresholds = thresholdConfig.getThresholds();
                if (state.thresholdExceededCounts.length != thresholds.length) {
                    state.thresholdExceededCounts = Arrays.copyOf(state.thresholdExceededCounts, thresholds.length);
                }
                for (int i = 0; i < thresholds.length; i++) {
                    if (durationSeconds > thresholds[i]) state.thresholdExceededCounts[i]++;
                }
            } else {
                state.totalUnmatched++;
            }
        }
    }

    // ----------------------------------------------------------------
    // Build a result snapshot from current state
    // ----------------------------------------------------------------
    private AnalysisResult buildResult(IncrementalState state, File sourceFile) {
        List<TransactionResult> results = new ArrayList<>(state.allResults);
        int size = results.size();
        double avg = size > 0 ? state.sum / size : 0;
        double min = size > 0 ? state.minSeconds : 0;
        double max = size > 0 ? state.maxSeconds : 0;

        double[] thresholds = thresholdConfig.getThresholds();
        Map<String, Long> thresholdCounts = new LinkedHashMap<>();
        for (int i = 0; i < thresholds.length; i++) {
            long count = i < state.thresholdExceededCounts.length ? state.thresholdExceededCounts[i] : 0;
            thresholdCounts.put(formatThresholdLabel(thresholds[i]), count);
        }

        double p50 = StatisticsUtil.computePercentile(results, 50);
        double p90 = StatisticsUtil.computePercentile(results, 90);
        double p95 = StatisticsUtil.computePercentile(results, 95);
        double p99 = StatisticsUtil.computePercentile(results, 99);
        double stdDev = StatisticsUtil.computeStdDev(results, avg);
        Map<Integer, Long> hourly = StatisticsUtil.computeHourlyTransactionCounts(results);
        List<long[]> ratePerMinute = StatisticsUtil.computeRatePerMinute(results);
        List<TransactionResult> anomalies = StatisticsUtil.findAnomalies(results, avg, stdDev, 3.0);
        List<String> duplicateIds = StatisticsUtil.findDuplicateIds(results);

        String serverName;
        try { serverName = java.net.InetAddress.getLocalHost().getHostName(); }
        catch (Exception e) { serverName = System.getenv().getOrDefault("COMPUTERNAME", "Unknown"); }

        return new AnalysisResult(results, state.totalUnmatched, avg, min, max, thresholdCounts,
                p50, p90, p95, p99, stdDev, hourly, ratePerMinute, anomalies, duplicateIds,
                state.errorLineCount, state.warnLineCount, sourceFile, serverName,
                new LinkedHashMap<>(state.hourlyErrorCounts));
    }

    // ----------------------------------------------------------------
    // One-shot full analysis (with progress callback)
    // ----------------------------------------------------------------
    public AnalysisResult analyze(File file, ProgressCallback progressCallback) throws IOException {
        cancelled = false;
        long fileSize = file.length();
        double[] thresholds = thresholdConfig.getThresholds();
        IncrementalState state = new IncrementalState(thresholds.length);
        long bytesRead = 0;
        int lastPercent = -1;

        try (BufferedReader reader = new BufferedReader(new FileReader(file), 1024 * 1024)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (cancelled) throw new IOException("Analysis cancelled by user.");

                bytesRead += line.length() + 1;
                if (progressCallback != null && fileSize > 0) {
                    int percent = (int) Math.min(100, (bytesRead * 100L) / fileSize);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        progressCallback.onProgress(percent);
                    }
                }
                processLine(line, state);
            }
        }

        state.totalUnmatched += state.pendingStarts.size();
        if (progressCallback != null) progressCallback.onProgress(100);

        return buildResult(state, file);
    }

    // ----------------------------------------------------------------
    // Incremental analysis — reads only NEW bytes since last call.
    // ----------------------------------------------------------------
    public AnalysisResult analyzeIncremental(File file, IncrementalState state) throws IOException {
        long fileSize = file.length();
        // Log rotation detection: if file is smaller than our offset, reset state
        if (fileSize < state.byteOffset) {
            state.byteOffset = 0;
            state.pendingStarts.clear();
            state.pendingStartStrings.clear();
            state.allResults.clear();
            state.totalUnmatched = 0;
            state.sum = 0;
            state.minSeconds = Double.MAX_VALUE;
            state.maxSeconds = 0;
            double[] thresholds = thresholdConfig.getThresholds();
            state.thresholdExceededCounts = new long[thresholds.length];
        }

        if (fileSize <= state.byteOffset) {
            return buildResult(state, file);
        }

        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            raf.seek(state.byteOffset);
            String line;
            while ((line = raf.readLine()) != null) {
                processLine(line, state);
            }
            state.byteOffset = raf.getFilePointer();
        }

        return buildResult(state, file);
    }

    public ThresholdConfig getThresholdConfig() {
        return thresholdConfig;
    }

    public static double[] getDefaultThresholds() {
        return new double[]{0.532, 5, 10, 15, 20, 25, 30, 60, 90};
    }

    public static String formatThresholdLabel(double threshold) {
        if (threshold == (long) threshold) {
            return (long) threshold + "s";
        } else {
            return threshold + "s";
        }
    }
}
