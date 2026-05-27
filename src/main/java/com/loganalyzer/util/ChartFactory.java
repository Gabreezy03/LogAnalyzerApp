package com.loganalyzer.util;

import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.TransactionResult;
import javafx.scene.chart.*;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ChartFactory {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /**
     * Returns elapsed seconds between first transaction's start and t's start time.
     * Handles midnight rollover.
     */
    private static double parseSecondsFromStart(TransactionResult first, TransactionResult t) {
        try {
            LocalTime startBase = LocalTime.parse(first.getStartTime(), TIME_FMT);
            LocalTime startT = LocalTime.parse(t.getStartTime(), TIME_FMT);
            long nanos = ChronoUnit.NANOS.between(startBase, startT);
            if (nanos < 0) nanos += 24L * 60L * 60L * 1_000_000_000L;
            return nanos / 1_000_000_000.0;
        } catch (Exception e) {
            return 0.0;
        }
    }

    /**
     * BarChart showing threshold breach counts.
     */
    public static BarChart<String, Number> buildThresholdBarChart(AnalysisResult result) {
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Threshold");
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Count");

        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setTitle("Threshold Breaches");
        chart.setLegendVisible(false);
        chart.setPrefWidth(480);
        chart.setPrefHeight(300);
        chart.setAnimated(false);

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Transactions Exceeded");
        for (Map.Entry<String, Long> entry : result.getThresholdCounts().entrySet()) {
            series.getData().add(new XYChart.Data<>("> " + entry.getKey(), entry.getValue()));
        }
        chart.getData().add(series);
        return chart;
    }

    /**
     * ScatterChart with X = seconds from first transaction's start time, Y = duration.
     * Samples up to 5000 points.
     */
    public static ScatterChart<Number, Number> buildScatterPlot(List<TransactionResult> transactions) {
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel("Time (seconds from start)");
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Duration (s)");

        ScatterChart<Number, Number> chart = new ScatterChart<>(xAxis, yAxis);
        chart.setTitle("Response Time Scatter");
        chart.setLegendVisible(false);
        chart.setPrefWidth(480);
        chart.setPrefHeight(300);
        chart.setAnimated(false);

        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        series.setName("Duration");

        if (!transactions.isEmpty()) {
            TransactionResult first = transactions.get(0);
            int step = transactions.size() > 5000 ? (transactions.size() / 5000 + 1) : 1;
            for (int i = 0; i < transactions.size(); i += step) {
                TransactionResult t = transactions.get(i);
                double x = parseSecondsFromStart(first, t);
                double y = t.getDurationSeconds();
                series.getData().add(new XYChart.Data<>(x, y));
            }
        }
        chart.getData().add(series);
        return chart;
    }

    /**
     * BarChart histogram of duration buckets.
     */
    public static BarChart<String, Number> buildHistogram(List<TransactionResult> transactions) {
        String[] bucketLabels = {"<1s", "1-2s", "2-5s", "5-10s", "10-20s", "20-30s", "30-60s", "60-90s", ">90s"};
        long[] counts = new long[9];

        for (TransactionResult r : transactions) {
            double d = r.getDurationSeconds();
            if (d < 1)       counts[0]++;
            else if (d < 2)  counts[1]++;
            else if (d < 5)  counts[2]++;
            else if (d < 10) counts[3]++;
            else if (d < 20) counts[4]++;
            else if (d < 30) counts[5]++;
            else if (d < 60) counts[6]++;
            else if (d < 90) counts[7]++;
            else             counts[8]++;
        }

        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("Duration Range");
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Count");

        BarChart<String, Number> chart = new BarChart<>(xAxis, yAxis);
        chart.setTitle("Distribution Histogram");
        chart.setLegendVisible(false);
        chart.setPrefWidth(480);
        chart.setPrefHeight(300);
        chart.setAnimated(false);

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        series.setName("Count");
        for (int i = 0; i < bucketLabels.length; i++) {
            series.getData().add(new XYChart.Data<>(bucketLabels[i], counts[i]));
        }
        chart.getData().add(series);
        return chart;
    }

    /**
     * LineChart sparkline showing last lastN transaction durations.
     * No legend, no symbols on data points.
     */
    public static LineChart<Number, Number> buildSparkline(List<TransactionResult> transactions, int lastN) {
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel("Index");
        xAxis.setTickLabelsVisible(false);
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Duration (s)");

        LineChart<Number, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setTitle("Live Sparkline - Last " + lastN);
        chart.setLegendVisible(false);
        chart.setPrefWidth(480);
        chart.setPrefHeight(300);
        chart.setAnimated(false);
        chart.setCreateSymbols(false);

        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        series.setName("Duration");

        int start = Math.max(0, transactions.size() - lastN);
        for (int i = start; i < transactions.size(); i++) {
            series.getData().add(new XYChart.Data<>(i - start, transactions.get(i).getDurationSeconds()));
        }
        chart.getData().add(series);
        return chart;
    }

    /**
     * Returns a moving average series for overlay on scatter plot.
     */
    public static XYChart.Series<Number, Number> buildMovingAverageSeries(List<TransactionResult> transactions, int window) {
        List<Double> ma = StatisticsUtil.computeMovingAverage(transactions, window);
        XYChart.Series<Number, Number> series = new XYChart.Series<>();
        series.setName("MA(" + window + ")");
        for (int i = 0; i < ma.size(); i++) {
            Double val = ma.get(i);
            if (val != null) {
                series.getData().add(new XYChart.Data<>(i, val));
            }
        }
        return series;
    }
}
