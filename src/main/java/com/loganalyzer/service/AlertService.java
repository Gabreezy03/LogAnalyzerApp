package com.loganalyzer.service;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AlertEvent;
import com.loganalyzer.model.TransactionResult;
import javafx.application.Platform;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class AlertService {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public void evaluate(List<TransactionResult> deltaTransactions, AppState appState) {
        double threshold = appState.alertThreshold.get();
        for (TransactionResult t : deltaTransactions) {
            double dur = t.getDurationSeconds();
            if (dur > threshold) {
                String level = dur > 90 ? "CRITICAL" : (dur > 30 ? "WARNING" : "INFO");
                String ts = LocalTime.now().format(FMT);
                AlertEvent event = new AlertEvent(ts, t.getId(), dur, level);
                Platform.runLater(() -> appState.alertEvents.add(event));
                Platform.runLater(() -> appState.consecutiveSlowCount.set(appState.consecutiveSlowCount.get() + 1));
                if ("CRITICAL".equals(level) && appState.soundAlertsEnabled.get()) {
                    playCriticalSound();
                }
                if (appState.desktopNotificationsEnabled.get()) {
                    showDesktopNotification(t.getId(), dur, level);
                }
            } else {
                Platform.runLater(() -> appState.consecutiveSlowCount.set(0));
            }
        }
    }

    private void playCriticalSound() {
        try {
            var url = getClass().getResource("/com/loganalyzer/sounds/alert.wav");
            if (url != null) {
                var clip = new javafx.scene.media.AudioClip(url.toExternalForm());
                clip.play();
            } else {
                java.awt.Toolkit.getDefaultToolkit().beep();
            }
        } catch (Exception e) {
            try {
                java.awt.Toolkit.getDefaultToolkit().beep();
            } catch (Exception ignored) {}
        }
    }

    private void showDesktopNotification(String txId, double dur, String level) {
        try {
            if (!java.awt.SystemTray.isSupported()) return;
            java.awt.SystemTray tray = java.awt.SystemTray.getSystemTray();
            var iconUrl = getClass().getResource("/com/loganalyzer/icon.png");
            java.awt.Image img;
            if (iconUrl != null) {
                img = java.awt.Toolkit.getDefaultToolkit().createImage(iconUrl);
            } else {
                img = java.awt.Toolkit.getDefaultToolkit().createImage(new byte[0]);
            }
            var icon = new java.awt.TrayIcon(img, "Log Analyzer");
            icon.setImageAutoSize(true);
            tray.add(icon);
            java.awt.TrayIcon.MessageType type = "CRITICAL".equals(level)
                    ? java.awt.TrayIcon.MessageType.ERROR : java.awt.TrayIcon.MessageType.WARNING;
            icon.displayMessage("Log Analyzer — " + level,
                    "Transaction " + txId + " took " + String.format("%.3f", dur) + "s", type);
            // Remove icon after a short delay
            Thread remover = new Thread(() -> {
                try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
                try { tray.remove(icon); } catch (Exception ignored) {}
            }, "tray-cleanup");
            remover.setDaemon(true);
            remover.start();
        } catch (Exception ignored) {}
    }
}
