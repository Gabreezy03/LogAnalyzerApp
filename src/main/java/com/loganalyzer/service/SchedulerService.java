package com.loganalyzer.service;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import javafx.application.Platform;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class SchedulerService {

    private ScheduledExecutorService executor;
    private ScheduledFuture<?> scheduledFuture;
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /**
     * Schedules the exportTask at a fixed rate derived from appState.autoExportIntervalHours.
     * The exportTask is a Runnable provided by the caller (e.g. triggers CSV export).
     */
    public void start(AppState appState, Runnable exportTask) {
        stop();
        int intervalHours = appState.autoExportIntervalHours.get();
        if (intervalHours < 1) intervalHours = 1;

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "auto-export-scheduler");
            t.setDaemon(true);
            return t;
        });

        final int finalInterval = intervalHours;
        scheduledFuture = executor.scheduleAtFixedRate(exportTask, finalInterval, finalInterval, TimeUnit.HOURS);
    }

    /**
     * Stops the scheduler and shuts down the executor.
     */
    public void stop() {
        if (scheduledFuture != null) {
            scheduledFuture.cancel(false);
            scheduledFuture = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    /**
     * Restarts the scheduler with updated settings from AppState.
     */
    public void restart(AppState appState, Runnable exportTask) {
        stop();
        start(appState, exportTask);
    }

    public boolean isRunning() {
        return scheduledFuture != null && !scheduledFuture.isDone();
    }

    /**
     * Convenience overload: schedules a CSV auto-export using ExportService.
     * resultSupplier provides the current AnalysisResult; statusCallback receives status messages.
     */
    public void startWithExport(int intervalHours, String exportFolder,
                                Supplier<AnalysisResult> resultSupplier,
                                Consumer<String> statusCallback) {
        stop();
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "auto-export-scheduler");
            t.setDaemon(true);
            return t;
        });

        scheduledFuture = executor.scheduleAtFixedRate(() -> {
            AnalysisResult result = resultSupplier.get();
            if (result == null || result.transactions.isEmpty()) {
                Platform.runLater(() -> statusCallback.accept("Auto-export skipped: no data."));
                return;
            }
            String timestamp = LocalDateTime.now().format(FILE_TS);
            File outFile = new File(exportFolder, "auto_export_" + timestamp + ".csv");
            try {
                new ExportService().exportCsv(result, outFile);
                Platform.runLater(() -> statusCallback.accept("Auto-exported: " + outFile.getName()));
            } catch (Exception e) {
                Platform.runLater(() -> statusCallback.accept("Auto-export failed: " + e.getMessage()));
            }
        }, intervalHours, intervalHours, TimeUnit.HOURS);
    }
}
