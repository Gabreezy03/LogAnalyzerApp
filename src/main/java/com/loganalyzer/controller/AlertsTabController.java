package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AlertEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;

import java.net.URL;
import java.text.DecimalFormat;
import java.util.ResourceBundle;

public class AlertsTabController implements Initializable {

    @FXML private Spinner<Double> alertThresholdSpinner;
    @FXML private CheckBox soundAlertCheck;
    @FXML private CheckBox desktopNotifCheck;
    @FXML private Label consecutiveLabel;
    @FXML private TableView<AlertEvent> alertsTable;
    @FXML private TableColumn<AlertEvent, String> alertTimeCol;
    @FXML private TableColumn<AlertEvent, String> alertIdCol;
    @FXML private TableColumn<AlertEvent, String> alertDurCol;
    @FXML private TableColumn<AlertEvent, String> alertLevelCol;

    private AppState appState;
    private static final DecimalFormat DF = new DecimalFormat("#,##0.000");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        setupSpinner();
    }

    private void setupSpinner() {
        SpinnerValueFactory<Double> factory =
                new SpinnerValueFactory.DoubleSpinnerValueFactory(0.1, 3600.0, 30.0, 1.0);
        alertThresholdSpinner.setValueFactory(factory);

        alertThresholdSpinner.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (appState != null && newVal != null) {
                appState.alertThreshold.set(newVal);
            }
        });
    }

    public void setAppState(AppState appState) {
        this.appState = appState;

        // Bind table to alert events
        alertsTable.setItems(appState.alertEvents);

        // Bind consecutive label
        consecutiveLabel.textProperty().bind(appState.consecutiveSlowCount.asString());

        // Bind checkboxes to appState
        soundAlertCheck.setSelected(appState.soundAlertsEnabled.get());
        soundAlertCheck.selectedProperty().addListener((obs, oldVal, newVal) ->
                appState.soundAlertsEnabled.set(newVal));
        appState.soundAlertsEnabled.addListener((obs, oldVal, newVal) ->
                soundAlertCheck.setSelected(newVal));

        desktopNotifCheck.setSelected(appState.desktopNotificationsEnabled.get());
        desktopNotifCheck.selectedProperty().addListener((obs, oldVal, newVal) ->
                appState.desktopNotificationsEnabled.set(newVal));
        appState.desktopNotificationsEnabled.addListener((obs, oldVal, newVal) ->
                desktopNotifCheck.setSelected(newVal));

        // Bind threshold spinner to appState
        if (alertThresholdSpinner.getValueFactory() != null) {
            alertThresholdSpinner.getValueFactory().setValue(appState.alertThreshold.get());
        }
        appState.alertThreshold.addListener((obs, oldVal, newVal) -> {
            if (alertThresholdSpinner.getValueFactory() != null) {
                alertThresholdSpinner.getValueFactory().setValue(newVal.doubleValue());
            }
        });
    }

    private void setupTable() {
        alertTimeCol.setCellValueFactory(new PropertyValueFactory<>("timestamp"));
        alertIdCol.setCellValueFactory(new PropertyValueFactory<>("transactionId"));
        alertDurCol.setCellValueFactory(data ->
                new javafx.beans.property.SimpleStringProperty(DF.format(data.getValue().getDurationSeconds())));
        alertLevelCol.setCellValueFactory(new PropertyValueFactory<>("level"));

        // Level column cell factory for color coding
        alertLevelCol.setCellFactory(col -> new TableCell<AlertEvent, String>() {
            @Override
            protected void updateItem(String level, boolean empty) {
                super.updateItem(level, empty);
                if (level == null || empty) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(level);
                    if ("CRITICAL".equals(level)) {
                        setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #991B1B; -fx-font-weight: bold;");
                    } else if ("WARNING".equals(level)) {
                        setStyle("-fx-background-color: #FFEDD5; -fx-text-fill: #9A3412; -fx-font-weight: bold;");
                    } else {
                        setStyle("-fx-text-fill: #374151;");
                    }
                }
            }
        });
    }

    @FXML
    private void onClearAlerts() {
        if (appState != null) {
            appState.alertEvents.clear();
            appState.consecutiveSlowCount.set(0);
        }
    }
}
