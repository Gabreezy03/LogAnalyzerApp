package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.SessionHistoryEntry;
import com.loganalyzer.service.ExportService;
import com.loganalyzer.service.ScheduledTaskService;
import com.loganalyzer.service.SchedulerService;
import com.loganalyzer.service.SessionHistoryService;
import com.loganalyzer.util.PreferencesUtil;
import com.loganalyzer.util.SecurityUtil;
import com.loganalyzer.util.ThemeManager;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.net.URL;
import java.util.ResourceBundle;

public class SettingsTabController implements Initializable {

    // ── Thresholds ────────────────────────────────────────────────────────────────
    @FXML private ListView<Double> thresholdList;
    @FXML private TextField newThresholdField;
    @FXML private Label thresholdErrorLabel;

    // ── Appearance ────────────────────────────────────────────────────────────────
    @FXML private CheckBox darkModeCheck;
    @FXML private CheckBox alwaysOnTopCheck;

    // ── Live monitor ──────────────────────────────────────────────────────────────
    @FXML private Slider pollIntervalSlider;
    @FXML private Label pollIntervalLabel;
    @FXML private CheckBox autoScrollCheck;

    // ── Session history ───────────────────────────────────────────────────────────
    @FXML private ListView<SessionHistoryEntry> historyList;

    // ── Column persistence ────────────────────────────────────────────────────────
    @FXML private CheckBox columnPersistCheck;

    // ── Email settings ────────────────────────────────────────────────────────────
    @FXML private TextField smtpHostField;
    @FXML private TextField smtpPortField;
    @FXML private TextField smtpUserField;
    @FXML private PasswordField smtpPasswordField;
    @FXML private TextField smtpFromField;
    @FXML private TextField emailToField;
    @FXML private TextField emailCcField;
    @FXML private CheckBox emailSslCheck;
    @FXML private Label emailStatusLabel;

    // ── Scheduled reports (Task Scheduler) ───────────────────────────────────────
    @FXML private TextField scheduledLogFileField;
    @FXML private Spinner<Integer> reportHourSpinner;
    @FXML private Spinner<Integer> reportMinuteSpinner;
    @FXML private CheckBox reportWeekdaysCheck;
    @FXML private CheckBox reportRunAsSystemCheck;
    @FXML private Label scheduleStatusLabel;
    // Legacy in-app scheduler (kept for backward compat, may not be in FXML any more)
    @FXML private CheckBox emailScheduleCheck;
    @FXML private Spinner<Integer> emailScheduleSpinner;

    // ── State ─────────────────────────────────────────────────────────────────────
    private AppState appState;
    private MainController mainController;
    private SchedulerService schedulerService;

    private final SessionHistoryService sessionHistoryService = new SessionHistoryService();
    private final ExportService exportService = new ExportService();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        pollIntervalSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            int seconds = newVal.intValue();
            pollIntervalLabel.setText(seconds + "s");
            if (appState != null) appState.liveIntervalSeconds.set(seconds);
        });

        // Legacy in-app scheduler spinner (may not be present in FXML)
        if (emailScheduleSpinner != null) {
            emailScheduleSpinner.setValueFactory(
                    new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 168, 6));
            emailScheduleSpinner.setEditable(true);
        }

        // Task-scheduler hour / minute spinners
        if (reportHourSpinner != null) {
            reportHourSpinner.setValueFactory(
                    new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 23, 7));
            reportHourSpinner.setEditable(true);
        }
        if (reportMinuteSpinner != null) {
            reportMinuteSpinner.setValueFactory(
                    new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 59, 0));
            reportMinuteSpinner.setEditable(true);
        }
    }

    public void setAppState(AppState appState) {
        this.appState = appState;

        // Thresholds
        thresholdList.setItems(appState.thresholdConfig.getObservableList());

        // Appearance
        darkModeCheck.setSelected(appState.darkMode.get());
        darkModeCheck.selectedProperty().addListener((obs, o, n) -> appState.darkMode.set(n));
        appState.darkMode.addListener((obs, o, n) ->
                Platform.runLater(() -> darkModeCheck.setSelected(n)));

        alwaysOnTopCheck.setSelected(appState.alwaysOnTop.get());
        alwaysOnTopCheck.selectedProperty().addListener((obs, o, n) -> appState.alwaysOnTop.set(n));
        appState.alwaysOnTop.addListener((obs, o, n) ->
                Platform.runLater(() -> alwaysOnTopCheck.setSelected(n)));

        autoScrollCheck.setSelected(appState.autoScrollEnabled.get());
        autoScrollCheck.selectedProperty().addListener((obs, o, n) -> appState.autoScrollEnabled.set(n));
        appState.autoScrollEnabled.addListener((obs, o, n) ->
                Platform.runLater(() -> autoScrollCheck.setSelected(n)));

        // Poll interval slider
        int interval = appState.liveIntervalSeconds.get();
        pollIntervalSlider.setValue(interval);
        pollIntervalLabel.setText(interval + "s");
        appState.liveIntervalSeconds.addListener((obs, o, n) -> Platform.runLater(() -> {
            pollIntervalSlider.setValue(n.intValue());
            pollIntervalLabel.setText(n.intValue() + "s");
        }));

        // Session history
        historyList.setItems(appState.sessionHistory);
        historyList.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                SessionHistoryEntry sel = historyList.getSelectionModel().getSelectedItem();
                if (sel != null && mainController != null) mainController.loadFile(sel.getFilePath());
            }
        });

        // Email fields — load from AppState (which was populated from saved prefs)
        smtpHostField.setText(appState.smtpHost.get());
        smtpPortField.setText(String.valueOf(appState.smtpPort.get()));
        smtpUserField.setText(appState.smtpUser.get());
        smtpPasswordField.setText(appState.smtpPassword.get());
        smtpFromField.setText(appState.smtpFrom.get());
        emailToField.setText(appState.emailTo.get());
        emailCcField.setText(appState.emailCc.get());
        emailSslCheck.setSelected(appState.emailSslEnabled.get());

        // Legacy in-app schedule
        if (emailScheduleCheck != null) emailScheduleCheck.setSelected(appState.emailScheduleEnabled.get());
        if (emailScheduleSpinner != null) emailScheduleSpinner.getValueFactory().setValue(appState.emailScheduleHours.get());

        // Task-scheduler schedule settings
        if (scheduledLogFileField != null) scheduledLogFileField.setText(appState.scheduledLogFile.get());
        if (reportHourSpinner   != null) reportHourSpinner.getValueFactory().setValue(appState.reportHour.get());
        if (reportMinuteSpinner != null) reportMinuteSpinner.getValueFactory().setValue(appState.reportMinute.get());
        if (reportWeekdaysCheck != null) reportWeekdaysCheck.setSelected(appState.reportWeekdaysOnly.get());
        if (reportRunAsSystemCheck != null) reportRunAsSystemCheck.setSelected(appState.reportRunAsSystem.get());

        updateScheduleStatusLabel();
    }

    public void setMainController(MainController mainController) {
        this.mainController = mainController;
    }

    public void setSchedulerService(SchedulerService service) {
        this.schedulerService = service;
    }

    // ── Threshold actions ─────────────────────────────────────────────────────────

    @FXML
    private void onAddThreshold() {
        thresholdErrorLabel.setText("");
        String text = newThresholdField.getText().trim();
        if (text.isEmpty()) { thresholdErrorLabel.setText("Please enter a value."); return; }
        try {
            double value = Double.parseDouble(text);
            if (value <= 0) { thresholdErrorLabel.setText("Value must be positive."); return; }
            appState.thresholdConfig.addThreshold(value);
            newThresholdField.clear();
        } catch (NumberFormatException e) {
            thresholdErrorLabel.setText("Invalid number: " + text);
        }
    }

    @FXML
    private void onRemoveThreshold() {
        Double selected = thresholdList.getSelectionModel().getSelectedItem();
        if (selected != null) appState.thresholdConfig.removeThreshold(selected);
        else thresholdErrorLabel.setText("Select a threshold to remove.");
    }

    // ── Appearance actions ────────────────────────────────────────────────────────

    @FXML
    private void onDarkModeToggle() {
        boolean dark = darkModeCheck.isSelected();
        appState.darkMode.set(dark);
        PreferencesUtil.putBoolean("darkMode", dark);
        Stage stage = getStage();
        if (stage != null) {
            if (dark) ThemeManager.applyDark(stage.getScene());
            else ThemeManager.applyLight(stage.getScene());
        }
    }

    @FXML
    private void onAlwaysOnTopToggle() {
        boolean onTop = alwaysOnTopCheck.isSelected();
        appState.alwaysOnTop.set(onTop);
        PreferencesUtil.putBoolean("alwaysOnTop", onTop);
        Stage stage = getStage();
        if (stage != null) stage.setAlwaysOnTop(onTop);
    }

    @FXML
    private void onClearHistory() {
        sessionHistoryService.clear();
        appState.sessionHistory.clear();
    }

    @FXML
    private void onResetColumns() {
        PreferencesUtil.putBoolean("columnPersist", false);
        columnPersistCheck.setSelected(false);
    }

    // ── Email actions ─────────────────────────────────────────────────────────────

    @FXML
    private void onEmailSslToggle() {
        if (appState != null) appState.emailSslEnabled.set(emailSslCheck.isSelected());
    }

    @FXML
    private void onSaveEmailSettings() {
        applyEmailFieldsToState();
        // Persist to Java Preferences
        PreferencesUtil.putString("smtpHost", appState.smtpHost.get());
        PreferencesUtil.putString("smtpPort", String.valueOf(appState.smtpPort.get()));
        PreferencesUtil.putString("smtpUser", appState.smtpUser.get());
        // Obfuscate password before writing to registry
        PreferencesUtil.putString("smtpPassword", SecurityUtil.obfuscate(appState.smtpPassword.get()));
        PreferencesUtil.putString("smtpFrom", appState.smtpFrom.get());
        PreferencesUtil.putString("emailTo", SecurityUtil.sanitizeEmailList(appState.emailTo.get()));
        PreferencesUtil.putString("emailCc", SecurityUtil.sanitizeEmailList(appState.emailCc.get()));
        PreferencesUtil.putBoolean("emailSsl", appState.emailSslEnabled.get());
        emailStatusLabel.setStyle("-fx-text-fill: #16A34A;");
        emailStatusLabel.setText("Settings saved.");
    }

    @FXML
    private void onTestEmail() {
        applyEmailFieldsToState();
        emailStatusLabel.setStyle("-fx-text-fill: #475569;");
        emailStatusLabel.setText("Sending test email...");

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                exportService.sendTestEmail(appState);
                return null;
            }
        };
        task.setOnSucceeded(e -> Platform.runLater(() -> {
            emailStatusLabel.setStyle("-fx-text-fill: #16A34A;");
            emailStatusLabel.setText("Test email sent successfully to " + appState.emailTo.get());
        }));
        task.setOnFailed(e -> Platform.runLater(() -> {
            Throwable ex = task.getException();
            emailStatusLabel.setStyle("-fx-text-fill: #DC2626;");
            emailStatusLabel.setText("Failed: " + (ex != null ? ex.getMessage() : "Unknown error"));
        }));
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    @FXML
    private void onSendEmailReport() {
        applyEmailFieldsToState();
        AnalysisResult result = appState.currentResult.get();
        if (result == null) {
            emailStatusLabel.setStyle("-fx-text-fill: #92400E;");
            emailStatusLabel.setText("No analysis result available. Run an analysis first.");
            return;
        }
        emailStatusLabel.setStyle("-fx-text-fill: #475569;");
        emailStatusLabel.setText("Sending report...");

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                exportService.exportEmail(result, appState);
                return null;
            }
        };
        task.setOnSucceeded(e -> Platform.runLater(() -> {
            emailStatusLabel.setStyle("-fx-text-fill: #16A34A;");
            emailStatusLabel.setText("Report sent to " + appState.emailTo.get());
        }));
        task.setOnFailed(e -> Platform.runLater(() -> {
            Throwable ex = task.getException();
            emailStatusLabel.setStyle("-fx-text-fill: #DC2626;");
            emailStatusLabel.setText("Send failed: " + (ex != null ? ex.getMessage() : "Unknown error"));
        }));
        Thread t = new Thread(task);
        t.setDaemon(true);
        t.start();
    }

    // ── Schedule actions ──────────────────────────────────────────────────────────

    @FXML
    private void onEmailScheduleToggle() {
        if (appState != null && emailScheduleCheck != null) {
            appState.emailScheduleEnabled.set(emailScheduleCheck.isSelected());
            if (emailScheduleSpinner != null)
                appState.emailScheduleHours.set(emailScheduleSpinner.getValue());
        }
    }

    @FXML
    private void onBrowseScheduledLog() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Select Log File for Scheduled Report");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Log Files", "*.log"));
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("All Files", "*.*"));
        File f = fc.showOpenDialog(getStage());
        if (f != null) {
            scheduledLogFileField.setText(f.getAbsolutePath());
            appState.scheduledLogFile.set(f.getAbsolutePath());
            PreferencesUtil.putString("scheduledLogFile", f.getAbsolutePath());
        }
    }

    @FXML
    private void onRegisterTask() {
        applyScheduleFieldsToState();
        saveSchedulePrefs();

        String exePath = ScheduledTaskService.getExePath();
        if (exePath.isBlank()) {
            setScheduleStatus(false, "Cannot determine EXE path. Ensure you are running the installed app (not the JAR directly).");
            return;
        }
        if (appState.scheduledLogFile.get().isBlank()) {
            setScheduleStatus(false, "Please select a Log File before registering the task.");
            return;
        }

        String time = String.format("%02d:%02d",
                appState.reportHour.get(), appState.reportMinute.get());

        setScheduleStatus(null, "Registering task...");
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                ScheduledTaskService.registerTask(
                        exePath, time,
                        appState.reportWeekdaysOnly.get(),
                        appState.reportRunAsSystem.get());
                return null;
            }
        };
        task.setOnSucceeded(e -> Platform.runLater(() -> {
            String next = ScheduledTaskService.getNextRunTime();
            String dayStr = appState.reportWeekdaysOnly.get() ? "weekdays" : "daily";
            setScheduleStatus(true,
                    "✔ Task REGISTERED — " + dayStr + " at " + time
                    + (next.isBlank() ? "" : " | Next run: " + next));
        }));
        task.setOnFailed(e -> Platform.runLater(() -> {
            Throwable ex = task.getException();
            String msg = ex != null ? ex.getMessage() : "Unknown error";
            if (msg != null && msg.contains("Access is denied")) {
                setScheduleStatus(false, "Access denied — right-click LogAnalyzerPro and 'Run as Administrator', then register again.");
            } else {
                setScheduleStatus(false, "Registration failed: " + msg);
            }
        }));
        Thread t = new Thread(task); t.setDaemon(true); t.start();
    }

    @FXML
    private void onUnregisterTask() {
        setScheduleStatus(null, "Removing task...");
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                ScheduledTaskService.unregisterTask();
                return null;
            }
        };
        task.setOnSucceeded(e -> Platform.runLater(() ->
                setScheduleStatus(false, "Task removed from Windows Task Scheduler.")));
        task.setOnFailed(e -> Platform.runLater(() -> {
            Throwable ex = task.getException();
            setScheduleStatus(false, "Remove failed: " + (ex != null ? ex.getMessage() : "Unknown"));
        }));
        Thread t = new Thread(task); t.setDaemon(true); t.start();
    }

    @FXML
    private void onRunHeadlessNow() {
        applyScheduleFieldsToState();
        saveSchedulePrefs();
        applyEmailFieldsToState();
        // Also save email settings so headless mode reads latest
        PreferencesUtil.putString("smtpHost", appState.smtpHost.get());
        PreferencesUtil.putString("smtpPort", String.valueOf(appState.smtpPort.get()));
        PreferencesUtil.putString("smtpUser", appState.smtpUser.get());
        PreferencesUtil.putString("smtpPassword", SecurityUtil.obfuscate(appState.smtpPassword.get()));
        PreferencesUtil.putString("smtpFrom", appState.smtpFrom.get());
        PreferencesUtil.putString("emailTo", appState.emailTo.get());
        PreferencesUtil.putString("emailCc", appState.emailCc.get());
        PreferencesUtil.putBoolean("emailSsl", appState.emailSslEnabled.get());

        if (appState.scheduledLogFile.get().isBlank()) {
            setScheduleStatus(false, "Please select a Log File first.");
            return;
        }

        setScheduleStatus(null, "Running report now...");
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                com.loganalyzer.HeadlessReportRunner.runInProcess();
                return null;
            }
        };
        task.setOnSucceeded(e -> Platform.runLater(() ->
                setScheduleStatus(true, "Report sent successfully.")));
        task.setOnFailed(e -> Platform.runLater(() -> {
            Throwable ex = task.getException();
            setScheduleStatus(false, "Report failed: " + (ex != null ? ex.getMessage() : "Unknown"));
        }));
        Thread t = new Thread(task); t.setDaemon(true); t.start();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────────

    private void applyEmailFieldsToState() {
        appState.smtpHost.set(smtpHostField.getText().trim());
        try {
            appState.smtpPort.set(Integer.parseInt(smtpPortField.getText().trim()));
        } catch (NumberFormatException ignored) {}
        appState.smtpUser.set(smtpUserField.getText().trim());
        appState.smtpPassword.set(smtpPasswordField.getText());
        appState.smtpFrom.set(smtpFromField.getText().trim());
        appState.emailTo.set(emailToField.getText().trim());
        appState.emailCc.set(emailCcField.getText().trim());
        appState.emailSslEnabled.set(emailSslCheck.isSelected());
        if (emailScheduleSpinner != null)
            appState.emailScheduleHours.set(emailScheduleSpinner.getValue());
    }

    private void applyScheduleFieldsToState() {
        if (scheduledLogFileField != null)
            appState.scheduledLogFile.set(scheduledLogFileField.getText().trim());
        if (reportHourSpinner != null)
            appState.reportHour.set(reportHourSpinner.getValue());
        if (reportMinuteSpinner != null)
            appState.reportMinute.set(reportMinuteSpinner.getValue());
        if (reportWeekdaysCheck != null)
            appState.reportWeekdaysOnly.set(reportWeekdaysCheck.isSelected());
        if (reportRunAsSystemCheck != null)
            appState.reportRunAsSystem.set(reportRunAsSystemCheck.isSelected());
    }

    private void saveSchedulePrefs() {
        PreferencesUtil.putString("scheduledLogFile", appState.scheduledLogFile.get());
        PreferencesUtil.putInt("reportHour", appState.reportHour.get());
        PreferencesUtil.putInt("reportMinute", appState.reportMinute.get());
        PreferencesUtil.putBoolean("reportWeekdaysOnly", appState.reportWeekdaysOnly.get());
        PreferencesUtil.putBoolean("reportRunAsSystem", appState.reportRunAsSystem.get());
    }

    private void updateScheduleStatusLabel() {
        if (scheduleStatusLabel == null) return;
        if (ScheduledTaskService.isTaskRegistered()) {
            String next = ScheduledTaskService.getNextRunTime();
            setScheduleStatus(true, "✔ Task REGISTERED" +
                    (next.isBlank() ? "" : " | Next run: " + next));
        } else {
            setScheduleStatus(false, "Task not registered — click 'Register Task' to set up.");
        }
    }

    /** null = neutral/pending, true = success (green), false = error/info (red/grey) */
    private void setScheduleStatus(Boolean ok, String msg) {
        if (scheduleStatusLabel == null) return;
        if (ok == null) {
            scheduleStatusLabel.setStyle("-fx-text-fill: #475569;");
        } else if (ok) {
            scheduleStatusLabel.setStyle("-fx-text-fill: #16A34A;");
        } else {
            scheduleStatusLabel.setStyle("-fx-text-fill: #DC2626;");
        }
        scheduleStatusLabel.setText(msg);
    }

    private Stage getStage() {
        try {
            return (Stage) thresholdList.getScene().getWindow();
        } catch (Exception e) {
            return null;
        }
    }
}
