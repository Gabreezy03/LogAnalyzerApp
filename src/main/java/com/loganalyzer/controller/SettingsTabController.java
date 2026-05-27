package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.SessionHistoryEntry;
import com.loganalyzer.service.ExportService;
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
import javafx.stage.Stage;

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
    @FXML private TextField emailToField;
    @FXML private TextField emailCcField;
    @FXML private CheckBox emailSslCheck;
    @FXML private Label emailStatusLabel;

    // ── Scheduled reports ─────────────────────────────────────────────────────────
    @FXML private CheckBox emailScheduleCheck;
    @FXML private Spinner<Integer> emailScheduleSpinner;
    @FXML private Label scheduleStatusLabel;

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

        SpinnerValueFactory<Integer> svf =
                new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 168, 6);
        emailScheduleSpinner.setValueFactory(svf);
        emailScheduleSpinner.setEditable(true);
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
        emailToField.setText(appState.emailTo.get());
        emailCcField.setText(appState.emailCc.get());
        emailSslCheck.setSelected(appState.emailSslEnabled.get());

        // Schedule
        emailScheduleCheck.setSelected(appState.emailScheduleEnabled.get());
        emailScheduleSpinner.getValueFactory().setValue(appState.emailScheduleHours.get());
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
        if (appState != null) {
            boolean enabled = emailScheduleCheck.isSelected();
            appState.emailScheduleEnabled.set(enabled);
            appState.emailScheduleHours.set(emailScheduleSpinner.getValue());
            updateScheduleStatusLabel();
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────────

    private void applyEmailFieldsToState() {
        appState.smtpHost.set(smtpHostField.getText().trim());
        try {
            appState.smtpPort.set(Integer.parseInt(smtpPortField.getText().trim()));
        } catch (NumberFormatException ignored) {}
        appState.smtpUser.set(smtpUserField.getText().trim());
        appState.smtpPassword.set(smtpPasswordField.getText());
        appState.emailTo.set(emailToField.getText().trim());
        appState.emailCc.set(emailCcField.getText().trim());
        appState.emailSslEnabled.set(emailSslCheck.isSelected());
        appState.emailScheduleHours.set(emailScheduleSpinner.getValue());
    }

    private void updateScheduleStatusLabel() {
        if (scheduleStatusLabel == null) return;
        if (appState != null && appState.emailScheduleEnabled.get()) {
            scheduleStatusLabel.setStyle("-fx-text-fill: #16A34A;");
            scheduleStatusLabel.setText("Scheduled: report every " +
                    appState.emailScheduleHours.get() + " hour(s).");
        } else {
            scheduleStatusLabel.setStyle("-fx-text-fill: #64748B;");
            scheduleStatusLabel.setText("Scheduled reports are disabled.");
        }
    }

    private Stage getStage() {
        try {
            return (Stage) thresholdList.getScene().getWindow();
        } catch (Exception e) {
            return null;
        }
    }
}
