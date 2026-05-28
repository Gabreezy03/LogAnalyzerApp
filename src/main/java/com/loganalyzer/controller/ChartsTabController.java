package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.TransactionResult;
import com.loganalyzer.util.ChartFactory;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.ScatterChart;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;

public class ChartsTabController implements Initializable {

    @FXML private VBox barChartContainer;
    @FXML private VBox scatterContainer;
    @FXML private VBox histogramContainer;
    @FXML private VBox sparklineContainer;
    @FXML private Spinner<Integer> maWindowSpinner;
    @FXML private Label chartStatusLabel;

    private AppState appState;

    /**
     * Identity reference of the last result we actually rendered.
     * Used by the safety-net poller to avoid redundant redraws.
     */
    private AnalysisResult lastRenderedResult = null;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        SpinnerValueFactory<Integer> valueFactory =
                new SpinnerValueFactory.IntegerSpinnerValueFactory(2, 100, 10);
        maWindowSpinner.setValueFactory(valueFactory);

        maWindowSpinner.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (appState != null && appState.currentResult.get() != null) {
                refreshCharts();
            }
        });

        // ── Safety-net poller ─────────────────────────────────────────────────
        // Checks every 5 s whether a new result is available and renders it.
        //
        // Why: the Charts tab is lazy-loaded (FXML + setAppState() only called
        // when the user first clicks the tab). If the Monitor tab runs an
        // analysis BEFORE Charts is ever opened, the currentResult change-
        // listener has not been registered yet and the event is missed.
        //
        // This poller is the belt-and-suspenders guarantee: no matter what
        // order the user visits the tabs in, charts will reflect the latest
        // result within 5 seconds.
        Timeline resultPoller = new Timeline(
                new KeyFrame(Duration.seconds(5), e -> pollForNewResult()));
        resultPoller.setCycleCount(Animation.INDEFINITE);
        resultPoller.play();
    }

    /** Called by the 5-second timer — renders only if the result object changed. */
    private void pollForNewResult() {
        if (appState == null) return;
        AnalysisResult cur = appState.currentResult.get();
        if (cur != null && cur != lastRenderedResult) {
            refreshCharts();
        }
    }

    public void setAppState(AppState appState) {
        this.appState = appState;

        // Primary path: change-listener fires synchronously on the FX thread
        // whenever currentResult is set — works when this tab is already open.
        appState.currentResult.addListener((obs, oldResult, newResult) -> {
            if (newResult != null) {
                Platform.runLater(this::refreshCharts);
            }
        });

        // Sparkline also tracks the live transaction list
        appState.allTransactions.addListener((ListChangeListener<TransactionResult>) change ->
                Platform.runLater(this::refreshSparkline));

        // Secondary path: if a result was already set while this tab was still
        // unloaded (Monitor pushed a result before user opened Charts), render
        // it immediately now that we have appState.
        if (appState.currentResult.get() != null) {
            Platform.runLater(this::refreshCharts);
        } else if (!appState.allTransactions.isEmpty()) {
            Platform.runLater(this::refreshSparkline);
        }
    }

    @FXML
    private void onRefreshCharts() {
        // Force-clear cached reference so the poller / button always redraws
        lastRenderedResult = null;
        refreshCharts();
    }

    private void refreshCharts() {
        if (appState == null) return;
        AnalysisResult result = appState.currentResult.get();
        if (result == null) {
            chartStatusLabel.setText("No data — run an analysis in Overview, or use Monitor → Analyze Now.");
            return;
        }

        // Already rendered this exact result object — skip redundant redraw
        if (result == lastRenderedResult) return;
        lastRenderedResult = result;

        try {
            int maWindow = maWindowSpinner.getValue() != null ? maWindowSpinner.getValue() : 10;
            List<TransactionResult> transactions = result.transactions;

            // ── Bar chart ─────────────────────────────────────────────────────
            barChartContainer.getChildren().clear();
            BarChart<String, Number> barChart = ChartFactory.buildThresholdBarChart(result);
            barChart.setMaxWidth(Double.MAX_VALUE);
            barChart.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(barChart, javafx.scene.layout.Priority.ALWAYS);
            barChartContainer.getChildren().add(barChart);

            // ── Scatter chart ─────────────────────────────────────────────────
            scatterContainer.getChildren().clear();
            ScatterChart<Number, Number> scatterChart = ChartFactory.buildScatterPlot(transactions);
            scatterChart.setMaxWidth(Double.MAX_VALUE);
            scatterChart.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(scatterChart, javafx.scene.layout.Priority.ALWAYS);
            scatterContainer.getChildren().add(scatterChart);

            // ── Histogram ─────────────────────────────────────────────────────
            histogramContainer.getChildren().clear();
            BarChart<String, Number> histogram = ChartFactory.buildHistogram(transactions);
            histogram.setMaxWidth(Double.MAX_VALUE);
            histogram.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(histogram, javafx.scene.layout.Priority.ALWAYS);
            histogramContainer.getChildren().add(histogram);

            // ── Sparkline ─────────────────────────────────────────────────────
            sparklineContainer.getChildren().clear();
            LineChart<Number, Number> sparkline = ChartFactory.buildSparkline(transactions, 60);
            sparkline.setMaxWidth(Double.MAX_VALUE);
            sparkline.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(sparkline, javafx.scene.layout.Priority.ALWAYS);
            sparklineContainer.getChildren().add(sparkline);

            // ── Status label ──────────────────────────────────────────────────
            if (transactions.isEmpty()) {
                chartStatusLabel.setText(
                        "Analysis ran but found 0 transactions. "
                        + "The monitored file may not contain 'About to process' / "
                        + "'Finished processing' lines at INFO level.");
            } else {
                chartStatusLabel.setText(
                        "Charts updated — " + transactions.size() + " transactions"
                        + " | avg: " + String.format("%.2f", result.avgSeconds) + "s"
                        + " | " + result.errorLineCount + " errors"
                        + " | MA window: " + maWindow);
            }

        } catch (Exception ex) {
            lastRenderedResult = null; // allow retry on next poll
            chartStatusLabel.setText("Chart render error: " + ex.getClass().getSimpleName()
                    + (ex.getMessage() != null ? " — " + ex.getMessage() : ""));
            ex.printStackTrace();
        }
    }

    private void refreshSparkline() {
        if (appState == null) return;
        List<TransactionResult> transactions = appState.allTransactions;
        if (transactions.isEmpty()) return;

        sparklineContainer.getChildren().clear();
        LineChart<Number, Number> sparkline =
                ChartFactory.buildSparkline(new java.util.ArrayList<>(transactions), 60);
        sparkline.setMaxWidth(Double.MAX_VALUE);
        sparkline.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(sparkline, javafx.scene.layout.Priority.ALWAYS);
        sparklineContainer.getChildren().add(sparkline);
    }
}
