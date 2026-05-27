package com.loganalyzer.controller;

import com.loganalyzer.LogAnalyzer;
import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.TransactionResult;
import com.loganalyzer.service.FolderWatchService;
import com.loganalyzer.util.StatisticsUtil;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.net.URL;
import java.text.DecimalFormat;
import java.util.*;

public class MultiFileTabController implements Initializable {

    // Mode toggles
    @FXML private ToggleButton compareModeBtn;
    @FXML private ToggleButton mergeModeBtn;
    @FXML private ToggleButton watchModeBtn;

    // Panes
    @FXML private VBox comparePane;
    @FXML private VBox mergePane;
    @FXML private VBox folderWatchPane;

    // Compare
    @FXML private TextField fileAPathField;
    @FXML private TextField fileBPathField;
    @FXML private Label fileAStatsLabel;
    @FXML private Label fileBStatsLabel;
    @FXML private Label compareResultLabel;

    // Merge
    @FXML private ListView<String> mergeFileList;
    @FXML private Label mergeStatusLabel;

    // Folder Watch
    @FXML private TextField watchFolderField;
    @FXML private Button startWatchButton;
    @FXML private Label watchStatusLabel;
    @FXML private TextArea watchLogArea;

    private AppState appState;
    private MainController mainController;
    private File fileA;
    private File fileB;
    private AnalysisResult resultA;
    private AnalysisResult resultB;
    private final FolderWatchService folderWatchService = new FolderWatchService();
    private boolean watching = false;
    private static final DecimalFormat DF = new DecimalFormat("#,##0.000");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // Default: compare pane visible
        showPane("compare");
        compareModeBtn.setSelected(true);
    }

    public void setAppState(AppState appState) {
        this.appState = appState;
    }

    public void setMainController(MainController mainController) {
        this.mainController = mainController;
    }

    @FXML
    private void onModeSelected() {
        if (compareModeBtn.isSelected()) {
            showPane("compare");
        } else if (mergeModeBtn.isSelected()) {
            showPane("merge");
        } else if (watchModeBtn.isSelected()) {
            showPane("watch");
        }
    }

    private void showPane(String mode) {
        comparePane.setVisible("compare".equals(mode));
        comparePane.setManaged("compare".equals(mode));
        mergePane.setVisible("merge".equals(mode));
        mergePane.setManaged("merge".equals(mode));
        folderWatchPane.setVisible("watch".equals(mode));
        folderWatchPane.setManaged("watch".equals(mode));
    }

    // ============================================================
    //  Compare
    // ============================================================
    @FXML
    private void onBrowseFileA() {
        File f = browseLogFile("Select File A");
        if (f != null) {
            fileA = f;
            fileAPathField.setText(f.getAbsolutePath());
            fileAStatsLabel.setText("");
            resultA = null;
        }
    }

    @FXML
    private void onBrowseFileB() {
        File f = browseLogFile("Select File B");
        if (f != null) {
            fileB = f;
            fileBPathField.setText(f.getAbsolutePath());
            fileBStatsLabel.setText("");
            resultB = null;
        }
    }

    @FXML
    private void onCompareFiles() {
        if (fileA == null || fileB == null) {
            compareResultLabel.setText("Please select both File A and File B.");
            return;
        }
        compareResultLabel.setText("Analyzing both files...");
        fileAStatsLabel.setText("Analyzing...");
        fileBStatsLabel.setText("Analyzing...");

        final File fa = fileA;
        final File fb = fileB;

        Task<AnalysisResult[]> task = new Task<>() {
            @Override
            protected AnalysisResult[] call() throws Exception {
                LogAnalyzer analyzerA = new LogAnalyzer(appState.thresholdConfig);
                LogAnalyzer analyzerB = new LogAnalyzer(appState.thresholdConfig);
                AnalysisResult ra = analyzerA.analyze(fa, null);
                AnalysisResult rb = analyzerB.analyze(fb, null);
                return new AnalysisResult[]{ra, rb};
            }
        };

        task.setOnSucceeded(e -> {
            AnalysisResult[] results = task.getValue();
            resultA = results[0];
            resultB = results[1];

            fileAStatsLabel.setText(buildStatsSummary(fa.getName(), resultA));
            fileBStatsLabel.setText(buildStatsSummary(fb.getName(), resultB));
            compareResultLabel.setText(buildComparisonSummary(resultA, resultB));
        });

        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            compareResultLabel.setText("Comparison failed: " + (ex != null ? ex.getMessage() : "Unknown error"));
            fileAStatsLabel.setText("");
            fileBStatsLabel.setText("");
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    private String buildStatsSummary(String name, AnalysisResult r) {
        return name + ": " + r.transactions.size() + " tx | "
                + "Avg: " + DF.format(r.avgSeconds) + "s | "
                + "Max: " + DF.format(r.maxSeconds) + "s | "
                + "P90: " + DF.format(r.p90) + "s | "
                + "P99: " + DF.format(r.p99) + "s";
    }

    private String buildComparisonSummary(AnalysisResult ra, AnalysisResult rb) {
        StringBuilder sb = new StringBuilder();
        sb.append("Comparison Result:\n");
        sb.append(String.format("  Transactions:  A=%d  B=%d  (delta: %+d)%n",
                ra.transactions.size(), rb.transactions.size(),
                rb.transactions.size() - ra.transactions.size()));
        sb.append(String.format("  Avg Duration:  A=%.3fs  B=%.3fs  (delta: %+.3fs)%n",
                ra.avgSeconds, rb.avgSeconds, rb.avgSeconds - ra.avgSeconds));
        sb.append(String.format("  Max Duration:  A=%.3fs  B=%.3fs  (delta: %+.3fs)%n",
                ra.maxSeconds, rb.maxSeconds, rb.maxSeconds - ra.maxSeconds));
        sb.append(String.format("  P90:           A=%.3fs  B=%.3fs  (delta: %+.3fs)%n",
                ra.p90, rb.p90, rb.p90 - ra.p90));
        sb.append(String.format("  P99:           A=%.3fs  B=%.3fs  (delta: %+.3fs)%n",
                ra.p99, rb.p99, rb.p99 - ra.p99));
        sb.append(String.format("  Anomalies:     A=%d  B=%d%n",
                ra.anomalies.size(), rb.anomalies.size()));
        return sb.toString();
    }

    // ============================================================
    //  Merge
    // ============================================================
    @FXML
    private void onAddMergeFile() {
        File f = browseLogFile("Add File to Merge");
        if (f != null && !mergeFileList.getItems().contains(f.getAbsolutePath())) {
            mergeFileList.getItems().add(f.getAbsolutePath());
        }
    }

    @FXML
    private void onRemoveMergeFile() {
        String selected = mergeFileList.getSelectionModel().getSelectedItem();
        if (selected != null) {
            mergeFileList.getItems().remove(selected);
        }
    }

    @FXML
    private void onMergeAndAnalyze() {
        List<String> paths = new ArrayList<>(mergeFileList.getItems());
        if (paths.isEmpty()) {
            mergeStatusLabel.setText("Please add at least one file.");
            return;
        }

        mergeStatusLabel.setText("Merging and analyzing " + paths.size() + " file(s)...");

        Task<AnalysisResult> task = new Task<>() {
            @Override
            protected AnalysisResult call() throws Exception {
                List<TransactionResult> all = new ArrayList<>();
                for (String path : paths) {
                    File f = new File(path);
                    if (!f.exists()) continue;
                    LogAnalyzer analyzer = new LogAnalyzer(appState.thresholdConfig);
                    AnalysisResult r = analyzer.analyze(f, null);
                    all.addAll(r.transactions);
                }
                // Sort by start time string
                all.sort(Comparator.comparing(TransactionResult::getStartTime));

                // Build synthetic AnalysisResult
                int size = all.size();
                double sum = 0, minS = Double.MAX_VALUE, maxS = 0;
                for (TransactionResult t : all) {
                    sum += t.getDurationSeconds();
                    if (t.getDurationSeconds() < minS) minS = t.getDurationSeconds();
                    if (t.getDurationSeconds() > maxS) maxS = t.getDurationSeconds();
                }
                double avg = size > 0 ? sum / size : 0;
                double min = size > 0 ? minS : 0;
                double max = size > 0 ? maxS : 0;
                double stdDev = StatisticsUtil.computeStdDev(all, avg);
                double p50 = StatisticsUtil.computePercentile(all, 50);
                double p90 = StatisticsUtil.computePercentile(all, 90);
                double p95 = StatisticsUtil.computePercentile(all, 95);
                double p99 = StatisticsUtil.computePercentile(all, 99);
                Map<Integer, Long> hourly = StatisticsUtil.computeHourlyTransactionCounts(all);
                List<long[]> rate = StatisticsUtil.computeRatePerMinute(all);
                List<TransactionResult> anomalies = StatisticsUtil.findAnomalies(all, avg, stdDev, 3.0);
                List<String> dupeIds = StatisticsUtil.findDuplicateIds(all);

                // Build threshold counts
                double[] thresholds = appState.thresholdConfig.getThresholds();
                long[] tCounts = new long[thresholds.length];
                for (TransactionResult t : all) {
                    for (int i = 0; i < thresholds.length; i++) {
                        if (t.getDurationSeconds() > thresholds[i]) tCounts[i]++;
                    }
                }
                Map<String, Long> thresholdCounts = new java.util.LinkedHashMap<>();
                for (int i = 0; i < thresholds.length; i++) {
                    thresholdCounts.put(LogAnalyzer.formatThresholdLabel(thresholds[i]), tCounts[i]);
                }

                return new AnalysisResult(all, 0, avg, min, max, thresholdCounts,
                        p50, p90, p95, p99, stdDev, hourly, rate, anomalies, dupeIds);
            }
        };

        task.setOnSucceeded(e -> {
            AnalysisResult merged = task.getValue();
            appState.allTransactions.setAll(merged.transactions);
            appState.currentResult.set(merged);
            mergeStatusLabel.setText("Merged: " + merged.transactions.size() + " transactions from " + paths.size() + " file(s).");
            if (mainController != null) {
                mainController.setStatus("Merged " + paths.size() + " files: " + merged.transactions.size() + " transactions");
                mainController.switchToTab(0);
            }
        });

        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            mergeStatusLabel.setText("Merge failed: " + (ex != null ? ex.getMessage() : "Unknown error"));
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    // ============================================================
    //  Folder Watch
    // ============================================================
    @FXML
    private void onBrowseWatchFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Folder to Watch");
        Stage stage = getStage();
        File dir = chooser.showDialog(stage);
        if (dir != null) {
            watchFolderField.setText(dir.getAbsolutePath());
        }
    }

    @FXML
    private void onToggleWatch() {
        if (watching) {
            folderWatchService.stop();
            watching = false;
            startWatchButton.setText("Start Watching");
            startWatchButton.setStyle("-fx-background-color: #16A34A; -fx-text-fill: white; -fx-font-weight: bold;");
            watchStatusLabel.setText("Stopped.");
            Platform.runLater(() -> watchLogArea.appendText("Watch stopped.\n"));
        } else {
            String folderPath = watchFolderField.getText().trim();
            if (folderPath.isEmpty()) {
                watchStatusLabel.setText("Please select a folder first.");
                return;
            }
            File dir = new File(folderPath);
            if (!dir.exists() || !dir.isDirectory()) {
                watchStatusLabel.setText("Invalid directory.");
                return;
            }
            watching = true;
            startWatchButton.setText("Stop Watching");
            startWatchButton.setStyle("-fx-background-color: #DC2626; -fx-text-fill: white; -fx-font-weight: bold;");
            watchStatusLabel.setText("Watching: " + dir.getAbsolutePath());
            Platform.runLater(() -> watchLogArea.appendText("Started watching: " + dir.getAbsolutePath() + "\n"));

            folderWatchService.start(dir, newFile -> {
                Platform.runLater(() -> {
                    watchLogArea.appendText("Detected: " + newFile.getName() + "\n");
                    watchLogArea.setScrollTop(Double.MAX_VALUE);
                    if (appState != null) {
                        appState.selectedFile.set(newFile);
                    }
                    if (mainController != null) {
                        mainController.loadFile(newFile.getAbsolutePath());
                    }
                });
            }, logMsg -> Platform.runLater(() -> {
                watchLogArea.appendText(logMsg + "\n");
                watchLogArea.setScrollTop(Double.MAX_VALUE);
            }));
        }
    }

    // ============================================================
    //  Helpers
    // ============================================================
    private File browseLogFile(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Log Files", "*.log"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("All Files", "*.*"));
        return chooser.showOpenDialog(getStage());
    }

    private Stage getStage() {
        try {
            return (Stage) compareModeBtn.getScene().getWindow();
        } catch (Exception e) {
            return null;
        }
    }
}
