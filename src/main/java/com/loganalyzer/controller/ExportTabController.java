package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.service.ExportService;
import com.loganalyzer.service.SchedulerService;
import com.loganalyzer.util.PreferencesUtil;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ResourceBundle;

public class ExportTabController implements Initializable {

    @FXML private Button csvExportButton;
    @FXML private Button excelExportButton;
    @FXML private Button pdfExportButton;
    @FXML private Label exportStatusLabel;

    @FXML private TextField smtpHostField;
    @FXML private TextField smtpPortField;
    @FXML private TextField smtpUserField;
    @FXML private PasswordField smtpPasswordField;
    @FXML private TextField emailToField;
    @FXML private Label emailStatusLabel;

    @FXML private TextField autoExportPathField;
    @FXML private Spinner<Integer> autoExportIntervalSpinner;
    @FXML private CheckBox autoExportCheckBox;
    @FXML private Label nextExportLabel;

    private AppState appState;
    private final ExportService exportService = new ExportService();
    private final SchedulerService schedulerService = new SchedulerService();
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        SpinnerValueFactory<Integer> spinnerFactory =
                new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 24, 1);
        autoExportIntervalSpinner.setValueFactory(spinnerFactory);
    }

    public void setAppState(AppState appState) {
        this.appState = appState;

        // Disable export buttons when there is no result
        csvExportButton.disableProperty().bind(appState.currentResult.isNull());
        excelExportButton.disableProperty().bind(appState.currentResult.isNull());
        pdfExportButton.disableProperty().bind(appState.currentResult.isNull());

        // Bind SMTP fields bidirectionally
        smtpHostField.setText(appState.smtpHost.get());
        smtpHostField.textProperty().addListener((obs, o, n) -> appState.smtpHost.set(n));
        appState.smtpHost.addListener((obs, o, n) -> { if (!smtpHostField.getText().equals(n)) smtpHostField.setText(n); });

        smtpPortField.setText(String.valueOf(appState.smtpPort.get()));
        smtpPortField.textProperty().addListener((obs, o, n) -> {
            try { appState.smtpPort.set(Integer.parseInt(n.trim())); } catch (Exception ignored) {}
        });

        smtpUserField.setText(appState.smtpUser.get());
        smtpUserField.textProperty().addListener((obs, o, n) -> appState.smtpUser.set(n));
        appState.smtpUser.addListener((obs, o, n) -> { if (!smtpUserField.getText().equals(n)) smtpUserField.setText(n); });

        emailToField.setText(appState.emailTo.get());
        emailToField.textProperty().addListener((obs, o, n) -> appState.emailTo.set(n));
        appState.emailTo.addListener((obs, o, n) -> { if (!emailToField.getText().equals(n)) emailToField.setText(n); });

        // Auto export settings
        String savedAutoPath = PreferencesUtil.getString("autoExportPath", "");
        if (!savedAutoPath.isEmpty()) {
            autoExportPathField.setText(savedAutoPath);
            appState.autoExportPath.set(savedAutoPath);
        }

        int savedInterval = PreferencesUtil.getInt("autoExportInterval", 1);
        if (autoExportIntervalSpinner.getValueFactory() != null) {
            autoExportIntervalSpinner.getValueFactory().setValue(savedInterval);
        }
        appState.autoExportIntervalHours.set(savedInterval);

        boolean autoEnabled = PreferencesUtil.getBoolean("autoExportEnabled", false);
        autoExportCheckBox.setSelected(autoEnabled);
        appState.autoExportEnabled.set(autoEnabled);
        if (autoEnabled) {
            startAutoExport();
        }
    }

    @FXML
    private void onExportCsv() {
        AnalysisResult result = getResult();
        if (result == null) return;

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export CSV");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV Files", "*.csv"));
        chooser.setInitialFileName("log_analysis.csv");
        File file = chooser.showSaveDialog(getStage());
        if (file == null) return;

        exportStatusLabel.setText("Exporting CSV...");
        runExportTask(() -> exportService.exportCsv(result, file),
                "CSV exported: " + file.getName());
    }

    @FXML
    private void onExportExcel() {
        AnalysisResult result = getResult();
        if (result == null) return;

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Excel");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel Files", "*.xlsx"));
        chooser.setInitialFileName("log_analysis.xlsx");
        File file = chooser.showSaveDialog(getStage());
        if (file == null) return;

        exportStatusLabel.setText("Exporting Excel...");
        runExportTask(() -> exportService.exportExcel(result, file),
                "Excel exported: " + file.getName());
    }

    @FXML
    private void onExportPdf() {
        AnalysisResult result = getResult();
        if (result == null) return;

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export PDF");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF Files", "*.pdf"));
        chooser.setInitialFileName("log_analysis.pdf");
        File file = chooser.showSaveDialog(getStage());
        if (file == null) return;

        exportStatusLabel.setText("Exporting PDF...");
        runExportTask(() -> exportService.exportPdf(result, file),
                "PDF exported: " + file.getName());
    }

    @FXML
    private void onSendEmail() {
        AnalysisResult result = getResult();
        if (result == null) {
            emailStatusLabel.setText("No data to export. Run an analysis first.");
            return;
        }

        String host = smtpHostField.getText().trim();
        String to = emailToField.getText().trim();
        if (host.isEmpty() || to.isEmpty()) {
            emailStatusLabel.setText("SMTP host and recipient email are required.");
            return;
        }

        // Sync fields to appState before sending
        appState.smtpHost.set(host);
        appState.smtpUser.set(smtpUserField.getText().trim());
        appState.emailTo.set(to);
        try {
            appState.smtpPort.set(Integer.parseInt(smtpPortField.getText().trim()));
        } catch (Exception ignored) {}
        // Note: password is in the PasswordField but not in appState for security;
        // we set it temporarily for the send
        appState.smtpPassword.set(smtpPasswordField.getText());

        emailStatusLabel.setText("Sending email...");
        final AnalysisResult finalResult = result;
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                exportService.exportEmail(finalResult, appState);
                return null;
            }
        };
        task.setOnSucceeded(e -> Platform.runLater(() ->
                emailStatusLabel.setText("Email sent successfully to " + to)));
        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            Platform.runLater(() ->
                    emailStatusLabel.setText("Email failed: " + (ex != null ? ex.getMessage() : "Unknown error")));
        });
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    @FXML
    private void onBrowseAutoExportPath() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select Auto-Export Output Folder");
        File dir = chooser.showDialog(getStage());
        if (dir != null) {
            autoExportPathField.setText(dir.getAbsolutePath());
            if (appState != null) appState.autoExportPath.set(dir.getAbsolutePath());
            PreferencesUtil.putString("autoExportPath", dir.getAbsolutePath());
        }
    }

    @FXML
    private void onAutoExportToggle() {
        boolean enabled = autoExportCheckBox.isSelected();
        if (appState != null) appState.autoExportEnabled.set(enabled);
        PreferencesUtil.putBoolean("autoExportEnabled", enabled);

        int interval = autoExportIntervalSpinner.getValue() != null ? autoExportIntervalSpinner.getValue() : 1;
        PreferencesUtil.putInt("autoExportInterval", interval);
        if (appState != null) appState.autoExportIntervalHours.set(interval);

        if (enabled) {
            startAutoExport();
        } else {
            schedulerService.stop();
            nextExportLabel.setText("Auto-export disabled.");
        }
    }

    private void startAutoExport() {
        String folder = autoExportPathField.getText().trim();
        if (folder.isEmpty()) {
            nextExportLabel.setText("Please set an output folder first.");
            autoExportCheckBox.setSelected(false);
            return;
        }

        int interval = autoExportIntervalSpinner.getValue() != null ? autoExportIntervalSpinner.getValue() : 1;
        schedulerService.startWithExport(interval, folder,
                () -> appState != null ? appState.currentResult.get() : null,
                status -> Platform.runLater(() -> nextExportLabel.setText(status)));

        LocalDateTime nextRun = LocalDateTime.now().plusHours(interval);
        nextExportLabel.setText("Next export: " + nextRun.format(DT_FMT));
    }

    private void runExportTask(ExportRunnable runnable, String successMsg) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                runnable.run();
                return null;
            }
        };
        task.setOnSucceeded(e -> Platform.runLater(() -> exportStatusLabel.setText(successMsg)));
        task.setOnFailed(e -> {
            Throwable ex = task.getException();
            Platform.runLater(() -> exportStatusLabel.setText("Export failed: " + (ex != null ? ex.getMessage() : "Unknown error")));
        });
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    private AnalysisResult getResult() {
        return appState != null ? appState.currentResult.get() : null;
    }

    private Stage getStage() {
        try {
            return (Stage) csvExportButton.getScene().getWindow();
        } catch (Exception e) {
            return null;
        }
    }

    @FunctionalInterface
    private interface ExportRunnable {
        void run() throws Exception;
    }
}
