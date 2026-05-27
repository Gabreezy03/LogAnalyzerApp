package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.service.MultiDirectoryWatchService;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;

import java.io.File;
import java.net.URL;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ResourceBundle;

public class MonitorTabController implements Initializable {

    @FXML private ListView<String> dirList;
    @FXML private TextArea eventLog;
    @FXML private Button startStopButton;
    @FXML private Label statusLabel;
    @FXML private Label dirCountLabel;

    private AppState appState;
    private final MultiDirectoryWatchService watchService = new MultiDirectoryWatchService();
    private static final DateTimeFormatter HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        eventLog.setEditable(false);
        eventLog.setWrapText(true);
        updateStartStopButton();
    }

    public void setAppState(AppState appState) {
        this.appState = appState;
        dirList.setItems(appState.watchedDirectories);
        dirCountLabel.setText("0 directories");
        appState.watchedDirectories.addListener(
                (javafx.collections.ListChangeListener<String>) c ->
                        Platform.runLater(() ->
                                dirCountLabel.setText(appState.watchedDirectories.size() + " director" +
                                        (appState.watchedDirectories.size() == 1 ? "y" : "ies"))));
    }

    // ── Button actions ────────────────────────────────────────────────────────────

    @FXML
    private void onAddDirectory() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Directory to Watch");
        Stage stage = (Stage) dirList.getScene().getWindow();
        File dir = chooser.showDialog(stage);
        if (dir == null) return;

        String path = dir.getAbsolutePath();
        if (appState.watchedDirectories.contains(path)) {
            appendLog("Already watching: " + path);
            return;
        }
        appState.watchedDirectories.add(path);
        if (watchService.isRunning()) {
            watchService.addDirectory(dir.toPath());
        }
        appendLog("Added: " + path);
    }

    @FXML
    private void onRemoveDirectory() {
        String selected = dirList.getSelectionModel().getSelectedItem();
        if (selected == null) {
            statusLabel.setText("Select a directory to remove.");
            return;
        }
        appState.watchedDirectories.remove(selected);
        watchService.removeDirectory(Path.of(selected));
        appendLog("Removed: " + selected);
        statusLabel.setText("");
    }

    @FXML
    private void onStartStop() {
        if (watchService.isRunning()) {
            stopWatching();
        } else {
            startWatching();
        }
        updateStartStopButton();
    }

    @FXML
    private void onClearLog() {
        eventLog.clear();
    }

    // ── Watch control ─────────────────────────────────────────────────────────────

    private void startWatching() {
        if (appState.watchedDirectories.isEmpty()) {
            statusLabel.setText("Add at least one directory first.");
            return;
        }
        watchService.start(this::onFileChanged, msg -> Platform.runLater(() -> appendLog(msg)));

        for (String path : appState.watchedDirectories) {
            watchService.addDirectory(Path.of(path));
        }
        statusLabel.setText("Watching " + appState.watchedDirectories.size() + " director" +
                (appState.watchedDirectories.size() == 1 ? "y" : "ies") + "...");
    }

    private void stopWatching() {
        watchService.stop();
        statusLabel.setText("Stopped.");
    }

    private void onFileChanged(Path dir, File file) {
        Platform.runLater(() -> {
            String time = LocalTime.now().format(HH_MM_SS);
            appendLog("[" + time + "] Changed: " + file.getName() + "  in  " + dir);
            statusLabel.setText("Last event: " + file.getName() + " — " + time);
        });
    }

    // ── UI helpers ────────────────────────────────────────────────────────────────

    private void updateStartStopButton() {
        if (watchService.isRunning()) {
            startStopButton.setText("Stop Watching");
            startStopButton.setStyle("-fx-background-color: #DC2626; -fx-text-fill: white; " +
                    "-fx-font-weight: bold; -fx-background-radius: 6;");
        } else {
            startStopButton.setText("Start Watching");
            startStopButton.setStyle("-fx-background-color: #16A34A; -fx-text-fill: white; " +
                    "-fx-font-weight: bold; -fx-background-radius: 6;");
        }
    }

    private void appendLog(String msg) {
        eventLog.appendText(msg + "\n");
    }

    public void shutdown() {
        if (watchService.isRunning()) watchService.stop();
    }
}
