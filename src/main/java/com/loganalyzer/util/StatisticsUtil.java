package com.loganalyzer.util;

import com.loganalyzer.model.TransactionResult;

import java.util.*;

public class StatisticsUtil {

    public static double computePercentile(List<TransactionResult> results, double p) {
        if (results.isEmpty()) return 0;
        List<Double> sorted = new ArrayList<>();
        for (TransactionResult r : results) sorted.add(r.getDurationSeconds());
        Collections.sort(sorted);
        int index = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
    }

    public static double computeStdDev(List<TransactionResult> results, double mean) {
        if (results.size() < 2) return 0;
        double sumSq = 0;
        for (TransactionResult r : results) {
            double diff = r.getDurationSeconds() - mean;
            sumSq += diff * diff;
        }
        return Math.sqrt(sumSq / results.size());
    }

    public static Map<Integer, Long> computeHourlyTransactionCounts(List<TransactionResult> results) {
        Map<Integer, Long> map = new TreeMap<>();
        for (int i = 0; i < 24; i++) map.put(i, 0L);
        for (TransactionResult r : results) {
            int hour = parseHour(r.getStartTime());
            map.merge(hour, 1L, Long::sum);
        }
        return map;
    }

    public static List<long[]> computeRatePerMinute(List<TransactionResult> results) {
        if (results.isEmpty()) return Collections.emptyList();
        Map<Integer, Long> minuteMap = new TreeMap<>();
        int baseMinute = parseMinuteOfDay(results.get(0).getStartTime());
        for (TransactionResult r : results) {
            int min = parseMinuteOfDay(r.getStartTime()) - baseMinute;
            if (min < 0) min += 24 * 60;
            minuteMap.merge(min, 1L, Long::sum);
        }
        List<long[]> result = new ArrayList<>();
        for (Map.Entry<Integer, Long> e : minuteMap.entrySet()) result.add(new long[]{e.getKey(), e.getValue()});
        return result;
    }

    public static List<Double> computeMovingAverage(List<TransactionResult> results, int windowSize) {
        List<Double> ma = new ArrayList<>();
        if (results.isEmpty() || windowSize < 1) return ma;
        double sum = 0;
        for (int i = 0; i < results.size(); i++) {
            sum += results.get(i).getDurationSeconds();
            if (i >= windowSize) sum -= results.get(i - windowSize).getDurationSeconds();
            if (i >= windowSize - 1) ma.add(sum / windowSize);
            else ma.add(null);
        }
        return ma;
    }

    public static List<TransactionResult> findAnomalies(List<TransactionResult> results, double mean, double stdDev, double sigmaThreshold) {
        List<TransactionResult> anomalies = new ArrayList<>();
        double cutoff = mean + sigmaThreshold * stdDev;
        for (TransactionResult r : results) if (r.getDurationSeconds() > cutoff) anomalies.add(r);
        return anomalies;
    }

    public static List<String> findDuplicateIds(List<TransactionResult> results) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (TransactionResult r : results) counts.merge(r.getId(), 1, Integer::sum);
        List<String> dupes = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) if (e.getValue() > 1) dupes.add(e.getKey());
        return dupes;
    }

    public static List<Integer> detectPeriodicSlowdowns(List<TransactionResult> results, double thresholdSeconds) {
        Map<Integer, Integer> minuteOfHourCount = new TreeMap<>();
        for (TransactionResult r : results) {
            if (r.getDurationSeconds() > thresholdSeconds) {
                int m = parseMinuteOfHour(r.getStartTime());
                minuteOfHourCount.merge(m, 1, Integer::sum);
            }
        }
        List<Integer> periodicMinutes = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : minuteOfHourCount.entrySet()) {
            if (e.getValue() >= 3) periodicMinutes.add(e.getKey());
        }
        return periodicMinutes;
    }

    private static int parseHour(String timeStr) {
        try { return Integer.parseInt(timeStr.substring(0, 2)); } catch (Exception e) { return 0; }
    }

    private static int parseMinuteOfDay(String timeStr) {
        try {
            int h = Integer.parseInt(timeStr.substring(0, 2));
            int m = Integer.parseInt(timeStr.substring(3, 5));
            return h * 60 + m;
        } catch (Exception e) { return 0; }
    }

    private static int parseMinuteOfHour(String timeStr) {
        try { return Integer.parseInt(timeStr.substring(3, 5)); } catch (Exception e) { return 0; }
    }
}
