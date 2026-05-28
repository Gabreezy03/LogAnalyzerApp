package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.TransactionResult;
import com.loganalyzer.service.SessionHistoryService;
import com.loganalyzer.util.PreferencesUtil;
import com.loganalyzer.util.SecurityUtil;
import com.loganalyzer.util.ThemeManager;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.ResourceBundle;

public class MainController implements Initializable {

    @FXML private TabPane mainTabPane;
    @FXML private Tab overviewTab;
    @FXML private Tab chartsTab;
    @FXML private Tab searchTab;
    @FXML private Tab alertsTab;
    @FXML private Tab multiFileTab;
    @FXML private Tab monitorTab;
    @FXML private Tab exportTab;
    @FXML private Tab settingsTab;
    @FXML private Label liveIndicatorLabel;
    @FXML private Label transactionCountLabel;
    @FXML private Label statusLabel;
    @FXML private Label fileCountLabel;
    @FXML private CheckBox darkModeToggle;
    @FXML private CheckBox alwaysOnTopCheck;

    private final AppState appState = new AppState();
    private Stage stage;
    private OverviewTabController overviewController;
    private final Map<Tab, Object> loadedControllers = new HashMap<>();
    private final SessionHistoryService sessionHistoryService = new SessionHistoryService();

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // Load overview immediately
        loadTab(overviewTab, "overview.fxml");

        // Lazy-load other tabs on first selection
        setupLazyTab(chartsTab, "charts.fxml");
        setupLazyTab(searchTab, "search.fxml");
        setupLazyTab(alertsTab, "alerts.fxml");
        setupLazyTab(multiFileTab, "multifile.fxml");
        setupLazyTab(monitorTab, "monitor.fxml");
        setupLazyTab(exportTab, "export.fxml");
        setupLazyTab(settingsTab, "settings.fxml");

        // Bindings
        appState.liveMode.addListener((obs, old, val) ->
            liveIndicatorLabel.setText(val ? "\uD83D\uDD34 LIVE" : ""));

        appState.allTransactions.addListener((ListChangeListener<TransactionResult>) c ->
            transactionCountLabel.setText(appState.allTransactions.size() + " transactions"));

        // Restore preferences
        boolean dark = PreferencesUtil.getBoolean("darkMode", false);
        appState.darkMode.set(dark);
        if (darkModeToggle != null) darkModeToggle.setSelected(dark);

        boolean onTop = PreferencesUtil.getBoolean("alwaysOnTop", false);
        appState.alwaysOnTop.set(onTop);
        if (alwaysOnTopCheck != null) alwaysOnTopCheck.setSelected(onTop);

        // Load session history
        sessionHistoryService.load().forEach(entry -> appState.sessionHistory.add(entry));

        // Restore saved email / SMTP preferences
        appState.smtpHost.set(PreferencesUtil.getString("smtpHost", ""));
        String savedPort = PreferencesUtil.getString("smtpPort", "587");
        try { appState.smtpPort.set(Integer.parseInt(savedPort)); } catch (NumberFormatException ignored) {}
        appState.smtpUser.set(PreferencesUtil.getString("smtpUser", ""));
        appState.smtpPassword.set(SecurityUtil.deobfuscate(PreferencesUtil.getString("smtpPassword", "")));
        appState.smtpFrom.set(PreferencesUtil.getString("smtpFrom", ""));
        appState.emailTo.set(PreferencesUtil.getString("emailTo", ""));
        appState.emailCc.set(PreferencesUtil.getString("emailCc", ""));
        appState.emailSslEnabled.set(PreferencesUtil.getBoolean("emailSsl", false));
        // Scheduled task / headless report
        appState.scheduledLogFile.set(PreferencesUtil.getString("scheduledLogFile", ""));
        appState.reportHour.set(PreferencesUtil.getInt("reportHour", 7));
        appState.reportMinute.set(PreferencesUtil.getInt("reportMinute", 0));
        appState.reportWeekdaysOnly.set(PreferencesUtil.getBoolean("reportWeekdaysOnly", false));
        appState.reportRunAsSystem.set(PreferencesUtil.getBoolean("reportRunAsSystem", true));

        setStatus("Ready");
    }

    private void loadTab(Tab tab, String fxmlName) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/loganalyzer/tabs/" + fxmlName));
            Node content = loader.load();
            tab.setContent(content);
            Object controller = loader.getController();
            loadedControllers.put(tab, controller);
            injectDependencies(controller);
            if (controller instanceof OverviewTabController) {
                overviewController = (OverviewTabController) controller;
            }
        } catch (IOException e) {
            tab.setContent(new Label("Failed to load: " + e.getMessage()));
        }
    }

    private void setupLazyTab(Tab tab, String fxmlName) {
        tab.selectedProperty().addListener((ChangeListener<Boolean>) (obs, wasSelected, isSelected) -> {
            if (isSelected && tab.getContent() == null) {
                loadTab(tab, fxmlName);
            }
        });
    }

    private void injectDependencies(Object controller) {
        if (controller instanceof OverviewTabController c) {
            c.setAppState(appState);
            c.setMainController(this);
        } else if (controller instanceof ChartsTabController c) {
            c.setAppState(appState);
        } else if (controller instanceof SearchTabController c) {
            c.setAppState(appState);
            c.setMainController(this);
        } else if (controller instanceof AlertsTabController c) {
            c.setAppState(appState);
        } else if (controller instanceof MultiFileTabController c) {
            c.setAppState(appState);
            c.setMainController(this);
        } else if (controller instanceof ExportTabController c) {
            c.setAppState(appState);
        } else if (controller instanceof MonitorTabController c) {
            c.setAppState(appState);
        } else if (controller instanceof SettingsTabController c) {
            c.setAppState(appState);
            c.setMainController(this);
        }
    }

    public void setStage(Stage stage) {
        this.stage = stage;
        stage.setAlwaysOnTop(PreferencesUtil.getBoolean("alwaysOnTop", false));
        if (PreferencesUtil.getBoolean("darkMode", false)) {
            ThemeManager.applyDark(stage.getScene());
        }
        stage.setOnCloseRequest(e -> {
            PreferencesUtil.putBoolean("darkMode", appState.darkMode.get());
            PreferencesUtil.putBoolean("alwaysOnTop", appState.alwaysOnTop.get());
        });
    }

    @FXML
    private void onToggleDarkMode() {
        boolean dark = darkModeToggle.isSelected();
        appState.darkMode.set(dark);
        if (stage != null) {
            if (dark) ThemeManager.applyDark(stage.getScene());
            else ThemeManager.applyLight(stage.getScene());
        }
    }

    @FXML
    private void onAlwaysOnTop() {
        boolean onTop = alwaysOnTopCheck.isSelected();
        appState.alwaysOnTop.set(onTop);
        if (stage != null) stage.setAlwaysOnTop(onTop);
    }

    public void setStatus(String msg) {
        if (statusLabel != null) statusLabel.setText(msg);
    }

    public void switchToTab(int index) {
        mainTabPane.getSelectionModel().select(index);
    }

    public AppState getAppState() {
        return appState;
    }

    public Stage getStage() {
        return stage;
    }

    public SessionHistoryService getSessionHistoryService() {
        return sessionHistoryService;
    }

    public void loadFile(String path) {
        File file = new File(path);
        if (file.exists() && overviewController != null) {
            switchToTab(0);
            overviewController.setFile(file);
        }
    }
}
