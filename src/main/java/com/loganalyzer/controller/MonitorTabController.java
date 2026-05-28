package com.loganalyzer.controller;

import com.loganalyzer.LogAnalyzer;
import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.service.MultiDirectoryWatchService;
import com.loganalyzer.util.PreferencesUtil;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class MonitorTabController implements Initializable {

    @FXML private ListView<String> dirList;
    @FXML private TextArea eventLog;
    @FXML private Button startStopButton;
    @FXML private Label statusLabel;
    @FXML private Label dirCountLabel;

    // Root-scan controls
    @FXML private TextField rootPathField;
    @FXML private Button scanButton;

    private AppState appState;
    private final MultiDirectoryWatchService watchService = new MultiDirectoryWatchService();
    private static final DateTimeFormatter HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String PREF_ROOT_PATH = "monitorRootPath";

    // ── Auto-analysis debounce ────────────────────────────────────────────────────
    /** Single-thread executor used purely to schedule debounced analysis tasks. */
    private final ScheduledExecutorService debouncer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "monitor-debounce");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> pendingAnalysis;
    private volatile File lastChangedFile;
    private final AtomicBoolean analysisRunning = new AtomicBoolean(false);

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        eventLog.setEditable(false);
        eventLog.setWrapText(true);
        updateStartStopButton();

        // Restore last-used root path (drive letter may differ per server — user browses once)
        String saved = PreferencesUtil.getString(PREF_ROOT_PATH, "");
        if (!saved.isBlank()) {
            rootPathField.setText(saved);
        }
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

    // ── Root-folder scan ──────────────────────────────────────────────────────────

    /**
     * Opens a DirectoryChooser so the user picks the root folder (e.g. D:\SXI).
     * Drive letter is never hardcoded — the chooser works on any server regardless
     * of how the volume is mounted.
     */
    @FXML
    private void onBrowseRoot() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Root Folder to Scan (e.g. D:\\SXI, E:\\Logs)");

        // Re-open at the last-used root if it still exists
        String lastRoot = rootPathField.getText();
        if (!lastRoot.isBlank()) {
            File lastDir = new File(lastRoot);
            if (lastDir.isDirectory()) chooser.setInitialDirectory(lastDir);
        }

        Stage stage = (Stage) dirList.getScene().getWindow();
        File chosen = chooser.showDialog(stage);
        if (chosen == null) return;

        rootPathField.setText(chosen.getAbsolutePath());
        PreferencesUtil.putString(PREF_ROOT_PATH, chosen.getAbsolutePath());
    }

    /**
     * Recursively walks every sub-folder under the chosen root and adds each one
     * to the watch list (skipping any already present).  Run on a daemon thread so
     * a deep tree (hundreds of folders) does not freeze the UI.
     */
    @FXML
    private void onScanRoot() {
        String rootText = rootPathField.getText();
        if (rootText == null || rootText.isBlank()) {
            statusLabel.setText("Browse to a root folder first.");
            return;
        }
        Path root = Path.of(rootText);
        if (!Files.isDirectory(root)) {
            statusLabel.setText("Folder not found: " + rootText);
            return;
        }

        // Disable scan button while scanning to prevent double-click
        scanButton.setDisable(true);
        statusLabel.setText("Scanning " + root.getFileName() + "...");
        appendLog("Scanning: " + root);

        Thread scanner = new Thread(() -> {
            List<String> toAdd = new ArrayList<>();
            try {
                Files.walk(root)
                        .filter(Files::isDirectory)
                        .map(p -> p.toAbsolutePath().normalize().toString())
                        .filter(p -> !appState.watchedDirectories.contains(p))
                        .forEach(toAdd::add);
            } catch (IOException e) {
                Platform.runLater(() -> {
                    statusLabel.setText("Scan error: " + e.getMessage());
                    appendLog("ERROR: " + e.getMessage());
                    scanButton.setDisable(false);
                });
                return;
            }

            Platform.runLater(() -> {
                if (toAdd.isEmpty()) {
                    statusLabel.setText("No new directories found under " + root.getFileName() + ".");
                    appendLog("Nothing new to add under: " + root);
                } else {
                    appState.watchedDirectories.addAll(toAdd);
                    if (watchService.isRunning()) {
                        toAdd.forEach(p -> watchService.addDirectory(Path.of(p)));
                    }
                    String noun = toAdd.size() == 1 ? "directory" : "directories";
                    String msg = "Added " + toAdd.size() + " " + noun + " from " + root.getFileName();
                    statusLabel.setText(msg);
                    appendLog(msg + " (" + root + ")");
                }
                scanButton.setDisable(false);
            });
        }, "dir-scanner");
        scanner.setDaemon(true);
        scanner.start();
    }

    // ── Manual add / remove ───────────────────────────────────────────────────────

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
    private void onClearAll() {
        for (String path : new ArrayList<>(appState.watchedDirectories)) {
            watchService.removeDirectory(Path.of(path));
        }
        appState.watchedDirectories.clear();
        appendLog("Cleared all watched directories.");
        statusLabel.setText("");
    }

    // ── Watch control ─────────────────────────────────────────────────────────────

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

        // Track the most recently changed file for debounced analysis
        lastChangedFile = file;

        // Cancel any already-pending analysis and reschedule after 3 s of quiet.
        // This prevents spawning a new analysis for every line appended to the log.
        if (pendingAnalysis != null && !pendingAnalysis.isDone()) {
            pendingAnalysis.cancel(false);
        }
        pendingAnalysis = debouncer.schedule(
                () -> analyzeChangedFile(lastChangedFile), 3, TimeUnit.SECONDS);
    }

    /**
     * Runs a full analysis on {@code file} in the background, then pushes the
     * result into {@link AppState} so Charts, Overview and Alerts all update.
     * <p>
     * If an analysis is already running the new request is silently skipped —
     * another debounce cycle will pick up any further changes.
     */
    private void analyzeChangedFile(File file) {
        if (file == null || !file.exists()) return;

        // Don't pile up concurrent analyses — skip if one is already in flight
        if (!analysisRunning.compareAndSet(false, true)) {
            Platform.runLater(() ->
                appendLog("[" + LocalTime.now().format(HH_MM_SS)
                        + "] Skipped — previous analysis still running."));
            return;
        }

        Platform.runLater(() -> {
            appendLog("[" + LocalTime.now().format(HH_MM_SS)
                    + "] Auto-analyzing: " + file.getName() + " …");
            statusLabel.setText("Analyzing " + file.getName() + " …");
        });

        Task<AnalysisResult> task = new Task<>() {
            @Override
            protected AnalysisResult call() throws Exception {
                LogAnalyzer analyzer = new LogAnalyzer(appState.thresholdConfig);
                return analyzer.analyze(file, null);
            }
        };

        task.setOnSucceeded(e -> {
            analysisRunning.set(false);
            AnalysisResult result = task.getValue();
            Platform.runLater(() -> {
                // Push into shared state — Charts tab and Overview will auto-refresh
                appState.currentResult.set(result);
                appState.allTransactions.setAll(result.transactions);

                String time = LocalTime.now().format(HH_MM_SS);
                appendLog("[" + time + "] ✔ " + file.getName()
                        + " — " + result.transactions.size() + " transactions"
                        + " | " + result.errorLineCount + " errors"
                        + " | " + String.format("%,d", result.totalLinesRead) + " lines");
                statusLabel.setText("Updated — " + result.transactions.size()
                        + " transactions from " + file.getName() + " at " + time);
            });
        });

        task.setOnFailed(e -> {
            analysisRunning.set(false);
            Throwable ex = task.getException();
            Platform.runLater(() ->
                appendLog("[" + LocalTime.now().format(HH_MM_SS) + "] ✘ Analysis failed: "
                        + (ex != null ? ex.getMessage() : "Unknown error")));
        });

        Thread t = new Thread(task, "monitor-analyzer");
        t.setDaemon(true);
        t.start();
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
        if (pendingAnalysis != null) pendingAnalysis.cancel(false);
        debouncer.shutdownNow();
        if (watchService.isRunning()) watchService.stop();
    }
}
