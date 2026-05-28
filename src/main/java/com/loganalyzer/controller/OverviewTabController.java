package com.loganalyzer.controller;

import com.loganalyzer.LogAnalyzer;
import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.LogFormat;
import com.loganalyzer.model.TransactionResult;
import com.loganalyzer.service.AlertService;
import com.loganalyzer.service.LogFormatDetector;
import com.loganalyzer.service.SessionHistoryService;
import com.loganalyzer.util.StatisticsUtil;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.layout.StackPane;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.*;
import java.net.URL;
import java.text.DecimalFormat;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class OverviewTabController implements Initializable {

    // ---- FXML bindings ----
    @FXML private StackPane dropZone;
    @FXML private Label filePathLabel;
    @FXML private Button analyzeButton;
    @FXML private Button liveButton;
    @FXML private Button cancelButton;
    @FXML private Button exportButton;
    @FXML private ProgressBar progressBar;
    @FXML private Label progressLabel;
    @FXML private Label liveStatusLabel;
    @FXML private Label errorLabel;
    @FXML private Label unmatchedLabel;
    @FXML private VBox resultsPane;

    // ---- Stat cards ----
    @FXML private Label totalCard;
    @FXML private Label avgCard;
    @FXML private Label minCard;
    @FXML private Label maxCard;
    @FXML private Label p90Card;
    @FXML private Label p99Card;
    @FXML private Label errorCountCard;
    @FXML private Label warnCountCard;
    @FXML private Label totalLinesCard;
    @FXML private Label errorRateLabel;
    @FXML private Label warnRateLabel;

    // ---- Smart Detection ----
    @FXML private Label anomalyLabel;
    @FXML private Label duplicateLabel;
    @FXML private Label periodicLabel;
    @FXML private Label stdDevLabel;

    // ---- Error log table ----
    @FXML private TableView<AnalysisResult.ErrorEntry> errorTable;
    @FXML private TableColumn<AnalysisResult.ErrorEntry, Long>   errLineCol;
    @FXML private TableColumn<AnalysisResult.ErrorEntry, String> errTimeCol;
    @FXML private TableColumn<AnalysisResult.ErrorEntry, String> errLevelCol;
    @FXML private TableColumn<AnalysisResult.ErrorEntry, String> errMsgCol;
    @FXML private Label errorTableCapLabel;

    // ---- Threshold table ----
    @FXML private TableView<ThresholdRow> thresholdTable;
    @FXML private TableColumn<ThresholdRow, String> thresholdLabelCol;
    @FXML private TableColumn<ThresholdRow, Long> thresholdCountCol;
    @FXML private TableColumn<ThresholdRow, String> thresholdPercentCol;

    // ---- Slowest table ----
    @FXML private TableView<TransactionResult> slowestTable;
    @FXML private TableColumn<TransactionResult, Integer> rankCol;
    @FXML private TableColumn<TransactionResult, String> idCol;
    @FXML private TableColumn<TransactionResult, String> durationCol;
    @FXML private TableColumn<TransactionResult, String> startCol;
    @FXML private TableColumn<TransactionResult, String> endCol;

    // ---- State ----
    // ---- Format detection ----
    @FXML private HBox formatBadgeBox;
    @FXML private Label detectedFormatLabel;
    @FXML private Label formatDescLabel;

    private AppState appState;
    private MainController mainController;
    private File selectedFile;
    private Task<AnalysisResult> currentTask;
    private LogAnalyzer analyzer;
    private static final DecimalFormat DF = new DecimalFormat("#,##0.000");
    private static final DecimalFormat DF_PCT = new DecimalFormat("0.0");
    private static final DateTimeFormatter HH_MM_SS = DateTimeFormatter.ofPattern("HH:mm:ss");

    // ---- Live monitoring state ----
    private Timeline liveTimeline;
    private volatile boolean isLiveMode = false;
    private volatile boolean isLiveUpdating = false;

    private final AlertService alertService = new AlertService();
    private final SessionHistoryService sessionHistoryService = new SessionHistoryService();
    private final LogFormatDetector formatDetector = new LogFormatDetector();

    // ---- Inner class for threshold table rows ----
    public static class ThresholdRow {
        private final SimpleStringProperty label;
        private final SimpleLongProperty count;
        private final SimpleStringProperty percent;
        private final double rawPercent;

        public ThresholdRow(String label, long count, String percent, double rawPercent) {
            this.label = new SimpleStringProperty(label);
            this.count = new SimpleLongProperty(count);
            this.percent = new SimpleStringProperty(percent);
            this.rawPercent = rawPercent;
        }

        public String getLabel() { return label.get(); }
        public SimpleStringProperty labelProperty() { return label; }
        public long getCount() { return count.get(); }
        public SimpleLongProperty countProperty() { return count; }
        public String getPercent() { return percent.get(); }
        public SimpleStringProperty percentProperty() { return percent; }
        public double getRawPercent() { return rawPercent; }
    }

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupDropZone();
        setupErrorTable();
        setupThresholdTable();
        setupSlowestTable();
        progressBar.setVisible(false);
        progressLabel.setVisible(false);
        cancelButton.setVisible(false);
        resultsPane.setVisible(false);
        resultsPane.setManaged(false);
        unmatchedLabel.setVisible(false);
        errorLabel.setVisible(false);
        liveStatusLabel.setVisible(false);
    }

    public void setAppState(AppState appState) {
        this.appState = appState;
        this.analyzer = new LogAnalyzer(appState.thresholdConfig);

        // React to results pushed by the Monitor tab's auto-analysis.
        // Only update if the user hasn't already loaded a file manually in this tab
        // (selectedFile != null means they made an explicit choice — don't overwrite it).
        appState.currentResult.addListener((obs, oldResult, newResult) -> {
            if (newResult != null && selectedFile == null) {
                Platform.runLater(() -> displayResults(newResult));
            }
        });
    }

    public void setMainController(MainController mainController) {
        this.mainController = mainController;
    }

    public void setFile(File file) {
        setSelectedFile(file);
    }

    // ============================================================
    //  Drop Zone
    // ============================================================
    private void setupDropZone() {
        dropZone.setOnDragOver(event -> {
            if (event.getGestureSource() != dropZone && event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
                dropZone.getStyleClass().removeAll("drop-zone");
                if (!dropZone.getStyleClass().contains("drop-zone-active"))
                    dropZone.getStyleClass().add("drop-zone-active");
            }
            event.consume();
        });

        dropZone.setOnDragExited(event -> {
            dropZone.getStyleClass().removeAll("drop-zone-active");
            if (!dropZone.getStyleClass().contains("drop-zone"))
                dropZone.getStyleClass().add("drop-zone");
            event.consume();
        });

        dropZone.setOnDragDropped(event -> {
            Dragboard db = event.getDragboard();
            boolean success = false;
            if (db.hasFiles()) {
                List<File> files = db.getFiles();
                if (!files.isEmpty()) {
                    File dropped = files.get(0);
                    if (dropped.getName().toLowerCase().endsWith(".log")) {
                        setSelectedFile(dropped);
                        success = true;
                    } else {
                        showError("Please drop a .log file.");
                    }
                }
            }
            dropZone.getStyleClass().removeAll("drop-zone-active");
            if (!dropZone.getStyleClass().contains("drop-zone"))
                dropZone.getStyleClass().add("drop-zone");
            event.setDropCompleted(success);
            event.consume();
        });
    }

    // ============================================================
    //  Table setup
    // ============================================================
    private void setupErrorTable() {
        errLineCol.setCellValueFactory(data ->
                new ReadOnlyObjectWrapper<>(data.getValue().lineNumber));
        errTimeCol.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().timestamp));
        errLevelCol.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().level));
        errMsgCol.setCellValueFactory(data ->
                new SimpleStringProperty(data.getValue().message));

        // Colour rows: ERROR = red tint, WARN = amber tint
        errorTable.setRowFactory(tv -> new TableRow<AnalysisResult.ErrorEntry>() {
            @Override
            protected void updateItem(AnalysisResult.ErrorEntry item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setStyle("");
                } else if ("ERROR".equals(item.level)) {
                    setStyle("-fx-background-color: #FEE2E2;");
                } else {
                    setStyle("-fx-background-color: #FEF9C3;");
                }
            }
        });

        // Allow copying the message with right-click
        ContextMenu ctx = new ContextMenu();
        MenuItem copyMsg = new MenuItem("Copy Message");
        copyMsg.setOnAction(e -> {
            AnalysisResult.ErrorEntry sel = errorTable.getSelectionModel().getSelectedItem();
            if (sel != null) {
                ClipboardContent cc = new ClipboardContent();
                cc.putString("[Line " + sel.lineNumber + "] " + sel.timestamp + " " + sel.level + " — " + sel.message);
                Clipboard.getSystemClipboard().setContent(cc);
            }
        });
        ctx.getItems().add(copyMsg);
        errorTable.setContextMenu(ctx);
    }

    private void setupThresholdTable() {
        thresholdLabelCol.setCellValueFactory(data -> data.getValue().labelProperty());
        thresholdCountCol.setCellValueFactory(data -> data.getValue().countProperty().asObject());
        thresholdPercentCol.setCellValueFactory(data -> data.getValue().percentProperty());
        thresholdPercentCol.setText("% of Total");

        thresholdTable.setRowFactory(tv -> new TableRow<ThresholdRow>() {
            @Override
            protected void updateItem(ThresholdRow item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setStyle("");
                } else {
                    double pct = item.getRawPercent();
                    if (pct > 20) setStyle("-fx-background-color: #FEE2E2;");
                    else if (pct >= 5) setStyle("-fx-background-color: #FEF9C3;");
                    else setStyle("-fx-background-color: #DCFCE7;");
                }
            }
        });
    }

    private void setupSlowestTable() {
        rankCol.setCellValueFactory(data -> {
            int index = slowestTable.getItems().indexOf(data.getValue()) + 1;
            return new ReadOnlyObjectWrapper<>(index);
        });
        idCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getId()));
        durationCol.setCellValueFactory(data ->
                new SimpleStringProperty(DF.format(data.getValue().getDurationSeconds())));
        startCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getStartTime()));
        endCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getEndTime()));

        slowestTable.setRowFactory(tv -> new TableRow<TransactionResult>() {
            @Override
            protected void updateItem(TransactionResult item, boolean empty) {
                super.updateItem(item, empty);
                if (item == null || empty) {
                    setStyle("");
                } else {
                    double dur = item.getDurationSeconds();
                    if (dur > 60) setStyle("-fx-background-color: #FEE2E2;");
                    else if (dur > 30) setStyle("-fx-background-color: #FFEDD5;");
                    else if (dur > 10) setStyle("-fx-background-color: #FEF9C3;");
                    else setStyle("");
                }
            }
        });

        // Context menu
        ContextMenu contextMenu = new ContextMenu();
        MenuItem copyIdItem = new MenuItem("Copy Transaction ID");
        copyIdItem.setOnAction(e -> {
            TransactionResult selected = slowestTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                ClipboardContent content = new ClipboardContent();
                content.putString(selected.getId());
                Clipboard.getSystemClipboard().setContent(content);
            }
        });
        MenuItem showInSearchItem = new MenuItem("Show in Search");
        showInSearchItem.setOnAction(e -> {
            TransactionResult selected = slowestTable.getSelectionModel().getSelectedItem();
            if (selected != null && mainController != null) {
                mainController.switchToTab(2);
            }
        });
        contextMenu.getItems().addAll(copyIdItem, showInSearchItem);
        slowestTable.setContextMenu(contextMenu);
    }

    // ============================================================
    //  Browse / file selection
    // ============================================================
    @FXML
    private void onBrowseFile() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Select Log File");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Log Files", "*.log"));
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("All Files", "*.*"));
        Stage stage = (Stage) analyzeButton.getScene().getWindow();
        File file = fileChooser.showOpenDialog(stage);
        if (file != null) setSelectedFile(file);
    }

    private void setSelectedFile(File file) {
        if (isLiveMode) stopLiveMonitor();
        selectedFile = file;
        if (appState != null) appState.selectedFile.set(file);
        filePathLabel.setText(file.getAbsolutePath());
        filePathLabel.setStyle("-fx-text-fill: #374151; -fx-font-style: normal;");
        analyzeButton.setDisable(false);
        liveButton.setDisable(false);
        clearError();
        detectAndShowFormat(file);
    }

    private void detectAndShowFormat(File file) {
        Thread t = new Thread(() -> {
            LogFormat fmt = formatDetector.detect(file);
            Platform.runLater(() -> {
                detectedFormatLabel.setText(fmt.name);
                formatDescLabel.setText(fmt.description);
                formatBadgeBox.setVisible(true);
                formatBadgeBox.setManaged(true);
                if (appState != null) {
                    appState.detectedFormatName.set(fmt.name);
                    appState.detectedFormatDescription.set(fmt.description);
                    appState.detectedFormatConfidence.set(fmt.confidence);
                }
                if (!fmt.supportsTransactionPairing && fmt.type != LogFormat.FormatType.UNKNOWN) {
                    showFormatWarning(fmt);
                }
            });
        });
        t.setDaemon(true);
        t.start();
    }

    private void showFormatWarning(LogFormat fmt) {
        errorLabel.setText("Note: Detected \"" + fmt.name + "\". Full transaction pairing requires the Custom App Format." +
                " Stats will be shown based on what can be extracted.");
        errorLabel.setStyle("-fx-text-fill: #92400E; -fx-font-size: 12;");
        errorLabel.setVisible(true);
    }

    // ============================================================
    //  One-shot Analyze
    // ============================================================
    @FXML
    private void onAnalyze() {
        if (selectedFile == null) { showError("Please select a log file first."); return; }
        if (appState == null) { showError("Application state not initialized."); return; }

        clearError();
        resultsPane.setVisible(false);
        resultsPane.setManaged(false);
        unmatchedLabel.setVisible(false);
        progressBar.setVisible(true);
        progressBar.setProgress(0);
        progressLabel.setVisible(true);
        progressLabel.setText("Analyzing... 0%");
        analyzeButton.setDisable(true);
        liveButton.setDisable(true);
        cancelButton.setVisible(true);
        if (mainController != null) mainController.setStatus("Analyzing " + selectedFile.getName() + "...");

        final File fileToAnalyze = selectedFile;
        currentTask = new Task<>() {
            @Override
            protected AnalysisResult call() throws Exception {
                return analyzer.analyze(fileToAnalyze, percent -> {
                    updateProgress(percent, 100);
                    Platform.runLater(() -> progressLabel.setText("Analyzing... " + percent + "%"));
                });
            }
        };

        progressBar.progressProperty().bind(currentTask.progressProperty());

        currentTask.setOnSucceeded(event -> {
            try {
                AnalysisResult result = currentTask.getValue();
                progressBar.progressProperty().unbind();
                progressBar.setProgress(1.0);
                progressLabel.setText("Analysis complete.");
                analyzeButton.setDisable(false);
                liveButton.setDisable(false);
                cancelButton.setVisible(false);

                // Determine delta (new transactions)
                int prevSize = appState.allTransactions.size();
                // Update shared state
                appState.allTransactions.setAll(result.transactions);
                appState.currentResult.set(result);

                // Evaluate alerts for all new transactions
                List<TransactionResult> delta = result.transactions.size() > prevSize
                        ? result.transactions.subList(prevSize, result.transactions.size())
                        : result.transactions;
                alertService.evaluate(delta, appState);

                // Record in session history
                sessionHistoryService.record(fileToAnalyze, result.transactions.size());
                // Also add to appState session history
                appState.sessionHistory.clear();
                sessionHistoryService.load().forEach(e -> appState.sessionHistory.add(e));

                displayResults(result);
                if (mainController != null)
                    mainController.setStatus("Analysis complete: " + result.transactions.size() + " transactions");
            } catch (Exception ex) {
                progressBar.progressProperty().unbind();
                progressBar.setVisible(false);
                progressLabel.setVisible(false);
                analyzeButton.setDisable(false);
                liveButton.setDisable(false);
                cancelButton.setVisible(false);
                showError("Analysis display error: " + ex.getClass().getSimpleName()
                        + (ex.getMessage() != null ? " — " + ex.getMessage() : ""));
                ex.printStackTrace();
            }
        });

        currentTask.setOnFailed(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setVisible(false);
            progressLabel.setVisible(false);
            analyzeButton.setDisable(false);
            liveButton.setDisable(false);
            cancelButton.setVisible(false);
            Throwable ex = currentTask.getException();
            showError("Analysis failed: " + (ex != null ? ex.getMessage() : "Unknown error"));
            if (mainController != null) mainController.setStatus("Analysis failed.");
        });

        currentTask.setOnCancelled(event -> {
            progressBar.progressProperty().unbind();
            progressBar.setVisible(false);
            progressLabel.setVisible(false);
            analyzeButton.setDisable(false);
            liveButton.setDisable(false);
            cancelButton.setVisible(false);
            if (mainController != null) mainController.setStatus("Analysis cancelled.");
        });

        Thread thread = new Thread(currentTask);
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void onCancel() {
        if (currentTask != null && currentTask.isRunning()) {
            analyzer.cancel();
            currentTask.cancel();
        }
    }

    // ============================================================
    //  Live Monitor
    // ============================================================
    @FXML
    private void onLiveMonitor() {
        if (isLiveMode) {
            stopLiveMonitor();
        } else {
            startLiveMonitor();
        }
    }

    private void startLiveMonitor() {
        if (selectedFile == null) { showError("Please select a log file first."); return; }

        clearError();
        isLiveMode = true;
        appState.liveMode.set(true);

        // Initialize incremental state
        LogAnalyzer.IncrementalState state = new LogAnalyzer.IncrementalState(
                appState.thresholdConfig.getThresholds().length);
        appState.liveState.set(state);

        liveButton.setText("Stop Live Monitor");
        liveButton.setStyle("-fx-background-color: #DC2626; -fx-text-fill: white; -fx-font-weight: bold;");
        analyzeButton.setDisable(true);
        cancelButton.setVisible(false);
        progressBar.setVisible(false);
        progressLabel.setVisible(false);

        resultsPane.setVisible(true);
        resultsPane.setManaged(true);
        liveStatusLabel.setVisible(true);
        liveStatusLabel.setText("\uD83D\uDD34 LIVE \u2014 Waiting for data...");

        if (mainController != null) mainController.setStatus("Live monitor started: " + selectedFile.getName());

        // Initial read immediately
        doLiveUpdate();

        int intervalSeconds = appState.liveIntervalSeconds.get();
        if (intervalSeconds < 1) intervalSeconds = 2;
        final int interval = intervalSeconds;
        liveTimeline = new Timeline(new KeyFrame(Duration.seconds(interval), e -> doLiveUpdate()));
        liveTimeline.setCycleCount(Timeline.INDEFINITE);
        liveTimeline.play();

        // Listen for interval changes
        appState.liveIntervalSeconds.addListener((obs, oldVal, newVal) -> {
            if (isLiveMode && liveTimeline != null) {
                liveTimeline.stop();
                int newInterval = newVal.intValue();
                if (newInterval < 1) newInterval = 1;
                liveTimeline = new Timeline(new KeyFrame(Duration.seconds(newInterval), e2 -> doLiveUpdate()));
                liveTimeline.setCycleCount(Timeline.INDEFINITE);
                liveTimeline.play();
            }
        });
    }

    private void stopLiveMonitor() {
        isLiveMode = false;
        appState.liveMode.set(false);
        if (liveTimeline != null) {
            liveTimeline.stop();
            liveTimeline = null;
        }
        liveButton.setText("Live Monitor");
        liveButton.setStyle("-fx-background-color: #D97706; -fx-text-fill: white; -fx-font-weight: bold; -fx-font-size: 13; -fx-background-radius: 6;");
        analyzeButton.setDisable(false);
        liveStatusLabel.setText("\u26AB Live monitor stopped.");
        if (mainController != null) mainController.setStatus("Live monitor stopped.");
    }

    private void doLiveUpdate() {
        if (isLiveUpdating || !isLiveMode || selectedFile == null) return;
        if (appState == null || appState.liveState.get() == null) return;
        isLiveUpdating = true;

        final LogAnalyzer.IncrementalState state = appState.liveState.get();
        final File fileSnapshot = selectedFile;

        Task<AnalysisResult> task = new Task<>() {
            @Override
            protected AnalysisResult call() throws Exception {
                return analyzer.analyzeIncremental(fileSnapshot, state);
            }
        };

        task.setOnSucceeded(e -> {
            try {
                isLiveUpdating = false;
                AnalysisResult result = task.getValue();

                // Determine delta transactions (newly added since last update)
                int prevSize = appState.allTransactions.size();
                List<TransactionResult> newTxList = result.transactions;
                List<TransactionResult> delta;
                if (newTxList.size() > prevSize) {
                    delta = new ArrayList<>(newTxList.subList(prevSize, newTxList.size()));
                } else {
                    delta = Collections.emptyList();
                }

                // Update shared state
                appState.allTransactions.setAll(result.transactions);
                appState.currentResult.set(result);

                // Evaluate alerts
                if (!delta.isEmpty()) {
                    alertService.evaluate(delta, appState);
                }

                displayResults(result);

                String now = LocalTime.now().format(HH_MM_SS);
                int count = result.transactions.size();
                String statusText = count == 0
                        ? "\uD83D\uDD34 LIVE \u2014 Waiting for data... (" + now + ")"
                        : "\uD83D\uDD34 LIVE \u2014 " + count + " transaction" + (count == 1 ? "" : "s") + " \u2014 Updated: " + now;
                liveStatusLabel.setText(statusText);

                // Auto-scroll if enabled
                if (appState.autoScrollEnabled.get() && !slowestTable.getItems().isEmpty()) {
                    slowestTable.scrollTo(0);
                }
            } catch (Exception ex) {
                isLiveUpdating = false;
                liveStatusLabel.setText("\u26A0 Live display error: " + ex.getClass().getSimpleName()
                        + (ex.getMessage() != null ? " \u2014 " + ex.getMessage() : ""));
                ex.printStackTrace();
            }
        });

        task.setOnFailed(e -> {
            isLiveUpdating = false;
            Throwable ex = task.getException();
            liveStatusLabel.setText("\u26A0 Live error: " + (ex != null ? ex.getMessage() : "Unknown"));
        });

        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    // ============================================================
    //  Display results
    // ============================================================
    private static final DecimalFormat DF_RATE = new DecimalFormat("0.0");

    private void displayResults(AnalysisResult result) {
        int total = result.transactions.size();
        totalCard.setText(String.valueOf(total));
        avgCard.setText(total > 0 ? DF.format(result.avgSeconds) + "s" : "N/A");
        minCard.setText(total > 0 ? DF.format(result.minSeconds) + "s" : "N/A");
        maxCard.setText(total > 0 ? DF.format(result.maxSeconds) + "s" : "N/A");
        p90Card.setText(total > 0 ? DF.format(result.p90) + "s" : "N/A");
        p99Card.setText(total > 0 ? DF.format(result.p99) + "s" : "N/A");

        // ── Error / Warning cards ─────────────────────────────────────────────
        long totalLines = result.totalLinesRead; // exact count from the analyser
        if (errorCountCard != null)  errorCountCard.setText(String.valueOf(result.errorLineCount));
        if (warnCountCard  != null)  warnCountCard.setText(String.valueOf(result.warnLineCount));
        if (totalLinesCard != null)  totalLinesCard.setText(totalLines > 0 ? String.format("%,d", totalLines) : "—");

        double errRate  = totalLines > 0 ? (result.errorLineCount * 100.0 / totalLines) : 0;
        double warnRate = totalLines > 0 ? (result.warnLineCount  * 100.0 / totalLines) : 0;
        if (errorRateLabel != null) errorRateLabel.setText(DF_RATE.format(errRate)  + "% of log lines");
        if (warnRateLabel  != null) warnRateLabel.setText(DF_RATE.format(warnRate) + "% of log lines");

        // ── Error log table ───────────────────────────────────────────────────
        if (errorTable != null) {
            errorTable.setItems(FXCollections.observableArrayList(result.errorEntries));
        }
        int captured = result.errorEntries.size();
        int total_ew = result.errorLineCount + result.warnLineCount;
        if (errorTableCapLabel != null) {
            if (captured >= 500 && total_ew > 500) {
                errorTableCapLabel.setText("Showing first 500 of " + total_ew + " entries");
            } else {
                errorTableCapLabel.setText(total_ew == 0 ? "" : total_ew + " entr" + (total_ew == 1 ? "y" : "ies"));
            }
        }

        // Threshold table
        List<ThresholdRow> thresholdRows = new ArrayList<>();
        for (Map.Entry<String, Long> entry : result.thresholdCounts.entrySet()) {
            long count = entry.getValue();
            double pct = total > 0 ? (count * 100.0 / total) : 0.0;
            thresholdRows.add(new ThresholdRow("> " + entry.getKey(), count, DF_PCT.format(pct) + "%", pct));
        }
        thresholdTable.setItems(FXCollections.observableArrayList(thresholdRows));

        // Smart Detection
        updateSmartDetection(result);

        // Top 20 slowest
        List<TransactionResult> sorted = new ArrayList<>(result.transactions);
        sorted.sort((a, b) -> Double.compare(b.getDurationSeconds(), a.getDurationSeconds()));
        slowestTable.setItems(FXCollections.observableArrayList(
                sorted.subList(0, Math.min(20, sorted.size()))));
        slowestTable.refresh();

        // Unmatched warning
        if (result.unmatchedCount > 0) {
            unmatchedLabel.setText("Warning: " + result.unmatchedCount + " unmatched transaction(s) found.");
            unmatchedLabel.setVisible(true);
        } else {
            unmatchedLabel.setVisible(false);
        }

        resultsPane.setVisible(true);
        resultsPane.setManaged(true);
        exportButton.setDisable(false);
    }

    private void updateSmartDetection(AnalysisResult result) {
        anomalyLabel.setText("Anomalies (>3\u03C3): " + result.anomalies.size());
        duplicateLabel.setText("Duplicate IDs: " + result.duplicateIds.size());
        stdDevLabel.setText("Std Dev: " + (result.transactions.isEmpty() ? "N/A" : DF.format(result.stdDevSeconds) + "s"));

        // Periodic slowdown detection
        List<Integer> periodicMinutes = StatisticsUtil.detectPeriodicSlowdowns(
                result.transactions, appState != null ? appState.alertThreshold.get() : 30.0);
        if (periodicMinutes.isEmpty()) {
            periodicLabel.setText("Periodic pattern: None detected");
        } else {
            StringBuilder sb = new StringBuilder("Periodic pattern at minutes: ");
            for (int i = 0; i < periodicMinutes.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(periodicMinutes.get(i));
            }
            periodicLabel.setText(sb.toString());
        }
    }

    // ============================================================
    //  Export
    // ============================================================
    @FXML
    private void onExport() {
        AnalysisResult result = appState != null ? appState.currentResult.get() : null;
        if (result == null) return;

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("Export Results as CSV");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV Files", "*.csv"));
        fileChooser.setInitialFileName("log_analysis_results.csv");
        Stage stage = (Stage) exportButton.getScene().getWindow();
        File saveFile = fileChooser.showSaveDialog(stage);
        if (saveFile == null) return;

        try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter(saveFile)))) {
            writer.println("=== SUMMARY ===");
            writer.println("Total Transactions," + result.transactions.size());
            writer.println("Average Duration (s)," + DF.format(result.avgSeconds));
            writer.println("Min Duration (s)," + DF.format(result.minSeconds));
            writer.println("Max Duration (s)," + DF.format(result.maxSeconds));
            writer.println("P90 (s)," + DF.format(result.p90));
            writer.println("P99 (s)," + DF.format(result.p99));
            writer.println("Std Dev (s)," + DF.format(result.stdDevSeconds));
            writer.println("Unmatched Count," + result.unmatchedCount);
            writer.println();

            writer.println("=== THRESHOLD ANALYSIS ===");
            writer.println("Threshold,Exceeded Count,% of Total");
            int total = result.transactions.size();
            for (Map.Entry<String, Long> entry : result.thresholdCounts.entrySet()) {
                long count = entry.getValue();
                double pct = total > 0 ? (count * 100.0 / total) : 0.0;
                writer.println("> " + entry.getKey() + "," + count + "," + DF_PCT.format(pct) + "%");
            }
            writer.println();

            writer.println("=== ALL TRANSACTIONS (sorted by duration desc) ===");
            writer.println("Rank,Transaction ID,Duration (s),Start Time,End Time");
            List<TransactionResult> sortedAll = new ArrayList<>(result.transactions);
            sortedAll.sort((a, b) -> Double.compare(b.getDurationSeconds(), a.getDurationSeconds()));
            int rank = 1;
            for (TransactionResult t : sortedAll) {
                writer.println(rank++ + "," + t.getId() + "," + DF.format(t.getDurationSeconds())
                        + "," + t.getStartTime() + "," + t.getEndTime());
            }

            showInfo("Export successful: " + saveFile.getAbsolutePath());
        } catch (IOException e) {
            showError("Export failed: " + e.getMessage());
        }
    }

    // ============================================================
    //  Helpers
    // ============================================================
    private void showError(String message) {
        errorLabel.setText(message);
        errorLabel.setVisible(true);
    }

    private void clearError() {
        errorLabel.setText("");
        errorLabel.setStyle("-fx-text-fill: #DC2626; -fx-font-size: 12; -fx-font-weight: bold;");
        errorLabel.setVisible(false);
    }

    private void showInfo(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("Export Complete");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
