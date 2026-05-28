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
// ScheduledFuture kept for pollerTask field

public class MonitorTabController implements Initializable {

    @FXML private ListView<String> dirList;
    @FXML private TextArea eventLog;
    @FXML private Button startStopButton;
    @FXML private Label statusLabel;
    @FXML private Label dirCountLabel;

    // Root-scan controls
    @FXML private TextField rootPathField;
    @FXML private Button scanButton;

    // Live stats banner
    @FXML private Label monTransCountLabel;
    @FXML private Label monAvgDurLabel;
    @FXML private Label monMaxDurLabel;
    @FXML private Label monErrorCountLabel;
    @FXML private Label monWarnCountLabel;
    @FXML private Label monLinesLabel;
    @FXML private Label monLastUpdatedLabel;

    private AppState appState;
    private final MultiDirectoryWatchService watchService = new MultiDirectoryWatchService();
    private static final DateTimeFormatter HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String PREF_ROOT_PATH = "monitorRootPath";

    // ── Auto-analysis polling ─────────────────────────────────────────────────────
    /**
     * Single-thread executor that polls every 3 s for pending changes.
     * Using a fixed-rate poll instead of a reset-debounce so that a continuously-
     * written log file (new lines arriving every few hundred ms) still triggers
     * an analysis — a reset-debounce would never fire on such a file.
     */
    private final ScheduledExecutorService poller = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "monitor-poller");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> pollerTask;
    private volatile File lastChangedFile;
    /** Wall-clock ms when the most recent file-change event was received. */
    private volatile long lastChangeMs = 0;
    /** Wall-clock ms when the most recent auto-analysis was STARTED (not completed). */
    private volatile long lastAnalyzedAtMs = 0;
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

        // Start the analysis poller — checks every 3 s whether a new analysis is due
        pollerTask = poller.scheduleWithFixedDelay(
                this::pollAndMaybeAnalyze, 3, 3, TimeUnit.SECONDS);

        int n = appState.watchedDirectories.size();
        statusLabel.setText("Watching " + n + " director" + (n == 1 ? "y" : "ies") + "…");
    }

    private void stopWatching() {
        if (pollerTask != null) { pollerTask.cancel(false); pollerTask = null; }
        watchService.stop();
        statusLabel.setText("Stopped.");
    }

    private void onFileChanged(Path dir, File file) {
        // Record the change — the poller decides when to trigger analysis
        lastChangedFile = file;
        lastChangeMs = System.currentTimeMillis();

        Platform.runLater(() -> {
            String time = LocalTime.now().format(HH_MM_SS);
            appendLog("[" + time + "] Changed: " + file.getName() + "  in  " + dir);
            statusLabel.setText("Last event: " + file.getName() + " — " + time);
        });
    }

    /**
     * Called by the poller every 3 s.  Triggers analysis when:
     * <ul>
     *   <li>A file has changed since the last analysis, AND</li>
     *   <li>At least 1 s has elapsed since the most recent write (brief quiet window), OR</li>
     *   <li>30 s have passed since the last analysis even if writes are still arriving.</li>
     * </ul>
     * This ensures an actively-written log (new lines every few hundred ms) still
     * gets analysed regularly, whereas a reset-debounce would never fire.
     */
    private void pollAndMaybeAnalyze() {
        if (lastChangedFile == null) return;
        long now = System.currentTimeMillis();
        boolean newChange      = lastChangeMs > lastAnalyzedAtMs;
        boolean brieflyQuiet   = (now - lastChangeMs) >= 1_000;
        boolean longOverdue    = (now - lastAnalyzedAtMs) >= 30_000 && newChange;
        if (!newChange) return;
        if (!brieflyQuiet && !longOverdue) return;
        analyzeChangedFile(lastChangedFile);
    }

    /**
     * Runs a full analysis on {@code file} in the background, then pushes the
     * result into {@link AppState} so Charts, Overview and Alerts all update.
     * Skips silently if an analysis is already in flight (the poller will retry
     * on the next cycle).
     */
    private void analyzeChangedFile(File file) {
        if (file == null || !file.exists()) return;
        if (!analysisRunning.compareAndSet(false, true)) return; // already running

        lastAnalyzedAtMs = System.currentTimeMillis(); // mark started so we don't re-trigger immediately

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

            // Push into shared AppState — Charts tab's 5-second poller and change-
            // listener will both pick this up and redraw the charts automatically.
            appState.currentResult.set(result);
            appState.allTransactions.setAll(result.transactions);

            String time = LocalTime.now().format(HH_MM_SS);
            String logLine = "[" + time + "] ✔ " + file.getName()
                    + " — " + result.transactions.size() + " transactions"
                    + " | avg " + String.format("%.2f", result.avgSeconds) + "s"
                    + " | max " + String.format("%.2f", result.maxSeconds) + "s"
                    + " | " + result.errorLineCount + " errors"
                    + " | " + result.warnLineCount + " warnings"
                    + " | " + String.format("%,d", result.totalLinesRead) + " lines";
            if (result.transactions.isEmpty()) {
                logLine += "  ⚠ No transactions matched — the monitored file may not"
                        + " contain 'About to process' / 'Finished processing' lines at INFO level";
            }
            final String finalLogLine = logLine;

            Platform.runLater(() -> {
                // Update event log
                appendLog(finalLogLine);
                statusLabel.setText("Updated at " + time + " — " + result.transactions.size()
                        + " transactions | Charts auto-refresh within 5 s");

                // Update live stats banner
                if (monTransCountLabel  != null) monTransCountLabel.setText(String.valueOf(result.transactions.size()));
                if (monAvgDurLabel      != null) monAvgDurLabel.setText(result.transactions.isEmpty() ? "—" : String.format("%.2fs", result.avgSeconds));
                if (monMaxDurLabel      != null) monMaxDurLabel.setText(result.transactions.isEmpty() ? "—" : String.format("%.2fs", result.maxSeconds));
                if (monErrorCountLabel  != null) monErrorCountLabel.setText(String.valueOf(result.errorLineCount));
                if (monWarnCountLabel   != null) monWarnCountLabel.setText(String.valueOf(result.warnLineCount));
                if (monLinesLabel       != null) monLinesLabel.setText(String.format("%,d", result.totalLinesRead));
                if (monLastUpdatedLabel != null) monLastUpdatedLabel.setText("Last updated: " + time
                        + (result.sourceFile != null ? "\n" + result.sourceFile.getName() : ""));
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

    /** Manually triggers an immediate analysis of the most recently changed (or any watched) file. */
    @FXML
    private void onAnalyzeNow() {
        File target = lastChangedFile;
        // If no file has changed yet, pick the first .log file from the watched directories
        if (target == null) {
            for (String dir : appState.watchedDirectories) {
                File[] logs = new File(dir).listFiles(
                        f -> f.isFile() && f.getName().toLowerCase().endsWith(".log"));
                if (logs != null && logs.length > 0) {
                    target = logs[0];
                    break;
                }
            }
        }
        if (target == null) {
            appendLog("[" + LocalTime.now().format(HH_MM_SS)
                    + "] No log file found in watched directories.");
            return;
        }
        lastChangedFile = target;
        lastChangeMs = System.currentTimeMillis() - 5_000; // force quiet-window check to pass
        analyzeChangedFile(target);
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
        if (pollerTask != null) pollerTask.cancel(false);
        poller.shutdownNow();
        if (watchService.isRunning()) watchService.stop();
    }
}
