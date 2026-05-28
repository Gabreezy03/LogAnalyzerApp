package com.loganalyzer.core;

import com.loganalyzer.LogAnalyzer;
import com.loganalyzer.model.AlertEvent;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.SessionHistoryEntry;
import com.loganalyzer.model.TransactionResult;
import javafx.beans.property.*;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.io.File;

public class AppState {
    public final ObservableList<TransactionResult> allTransactions = FXCollections.observableArrayList();
    public final ObjectProperty<AnalysisResult> currentResult = new SimpleObjectProperty<>();
    public final ObjectProperty<File> selectedFile = new SimpleObjectProperty<>();
    public final BooleanProperty liveMode = new SimpleBooleanProperty(false);
    public final ObjectProperty<LogAnalyzer.IncrementalState> liveState = new SimpleObjectProperty<>();
    public final ObservableList<AlertEvent> alertEvents = FXCollections.observableArrayList();
    public final ThresholdConfig thresholdConfig = new ThresholdConfig();
    public final BooleanProperty darkMode = new SimpleBooleanProperty(false);
    public final BooleanProperty alwaysOnTop = new SimpleBooleanProperty(false);
    public final ObservableList<SessionHistoryEntry> sessionHistory = FXCollections.observableArrayList();
    public final IntegerProperty consecutiveSlowCount = new SimpleIntegerProperty(0);
    public final DoubleProperty alertThreshold = new SimpleDoubleProperty(30.0);
    public final BooleanProperty soundAlertsEnabled = new SimpleBooleanProperty(true);
    public final BooleanProperty desktopNotificationsEnabled = new SimpleBooleanProperty(true);
    public final BooleanProperty autoScrollEnabled = new SimpleBooleanProperty(true);
    public final IntegerProperty liveIntervalSeconds = new SimpleIntegerProperty(2);
    public final StringProperty autoExportPath = new SimpleStringProperty("");
    public final IntegerProperty autoExportIntervalHours = new SimpleIntegerProperty(1);
    public final BooleanProperty autoExportEnabled = new SimpleBooleanProperty(false);

    // ── Email / SMTP ─────────────────────────────────────────────────────────────
    public final StringProperty smtpHost = new SimpleStringProperty("");
    public final IntegerProperty smtpPort = new SimpleIntegerProperty(587);
    public final StringProperty smtpUser = new SimpleStringProperty("");
    public final StringProperty smtpPassword = new SimpleStringProperty("");
    /** Explicit FROM address — required when smtpUser is blank (anonymous relay). */
    public final StringProperty smtpFrom = new SimpleStringProperty("");
    public final StringProperty emailTo = new SimpleStringProperty("");
    public final StringProperty emailCc = new SimpleStringProperty("");
    public final BooleanProperty emailSslEnabled = new SimpleBooleanProperty(false);
    public final BooleanProperty emailScheduleEnabled = new SimpleBooleanProperty(false);
    public final IntegerProperty emailScheduleHours = new SimpleIntegerProperty(6);

    // ── Windows Task Scheduler / headless report ──────────────────────────────────
    /** Log file path used by the headless scheduled report. */
    public final StringProperty scheduledLogFile = new SimpleStringProperty("");
    /** Hour of day (0–23) at which the scheduled report fires. */
    public final IntegerProperty reportHour = new SimpleIntegerProperty(7);
    /** Minute (0–59) at which the scheduled report fires. */
    public final IntegerProperty reportMinute = new SimpleIntegerProperty(0);
    /** true = weekdays only (Mon–Fri), false = every day. */
    public final BooleanProperty reportWeekdaysOnly = new SimpleBooleanProperty(false);
    /** true = try to register task as SYSTEM (requires admin). */
    public final BooleanProperty reportRunAsSystem = new SimpleBooleanProperty(true);

    // ── Log format detection ─────────────────────────────────────────────────────
    public final StringProperty detectedFormatName = new SimpleStringProperty("");
    public final StringProperty detectedFormatDescription = new SimpleStringProperty("");
    public final DoubleProperty detectedFormatConfidence = new SimpleDoubleProperty(0.0);

    // ── Multi-directory monitoring ────────────────────────────────────────────────
    public final ObservableList<String> watchedDirectories = FXCollections.observableArrayList();
}
