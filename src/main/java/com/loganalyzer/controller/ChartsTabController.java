package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.TransactionResult;
import com.loganalyzer.util.ChartFactory;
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
    }

    public void setAppState(AppState appState) {
        this.appState = appState;

        // Listen for result changes (triggered by analysis, live updates, or Monitor auto-analysis)
        appState.currentResult.addListener((obs, oldResult, newResult) -> {
            if (newResult != null) {
                Platform.runLater(this::refreshCharts);
            }
        });

        // Listen for live transaction list changes (sparkline updates)
        appState.allTransactions.addListener((ListChangeListener<TransactionResult>) change -> {
            Platform.runLater(this::refreshSparkline);
        });

        // If a result was already set before this tab was first opened (e.g. the Monitor tab
        // pushed a result while Charts was still unloaded due to lazy initialisation), render
        // it immediately — the listener above only fires for *future* changes.
        if (appState.currentResult.get() != null) {
            Platform.runLater(this::refreshCharts);
        } else if (!appState.allTransactions.isEmpty()) {
            Platform.runLater(this::refreshSparkline);
        }
    }

    @FXML
    private void onRefreshCharts() {
        refreshCharts();
    }

    private void refreshCharts() {
        if (appState == null) return;
        AnalysisResult result = appState.currentResult.get();
        if (result == null) {
            chartStatusLabel.setText("No data — run an analysis or start Monitor watching.");
            return;
        }

        try {
            int maWindow = maWindowSpinner.getValue() != null ? maWindowSpinner.getValue() : 10;
            List<TransactionResult> transactions = result.transactions;

            // Bar chart
            barChartContainer.getChildren().clear();
            BarChart<String, Number> barChart = ChartFactory.buildThresholdBarChart(result);
            barChart.setMaxWidth(Double.MAX_VALUE);
            barChart.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(barChart, javafx.scene.layout.Priority.ALWAYS);
            barChartContainer.getChildren().add(barChart);

            // Scatter chart
            scatterContainer.getChildren().clear();
            ScatterChart<Number, Number> scatterChart = ChartFactory.buildScatterPlot(transactions);
            scatterChart.setMaxWidth(Double.MAX_VALUE);
            scatterChart.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(scatterChart, javafx.scene.layout.Priority.ALWAYS);
            scatterContainer.getChildren().add(scatterChart);

            // Histogram
            histogramContainer.getChildren().clear();
            BarChart<String, Number> histogram = ChartFactory.buildHistogram(transactions);
            histogram.setMaxWidth(Double.MAX_VALUE);
            histogram.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(histogram, javafx.scene.layout.Priority.ALWAYS);
            histogramContainer.getChildren().add(histogram);

            // Sparkline
            sparklineContainer.getChildren().clear();
            LineChart<Number, Number> sparkline = ChartFactory.buildSparkline(transactions, 60);
            sparkline.setMaxWidth(Double.MAX_VALUE);
            sparkline.setMaxHeight(Double.MAX_VALUE);
            VBox.setVgrow(sparkline, javafx.scene.layout.Priority.ALWAYS);
            sparklineContainer.getChildren().add(sparkline);

            String msg = transactions.isEmpty()
                    ? "Analysis ran but found 0 transactions — log pattern may not match (needs 'About to process' / 'Finished processing' lines at INFO level)"
                    : "Charts updated — " + transactions.size() + " transactions | MA window: " + maWindow;
            chartStatusLabel.setText(msg);

        } catch (Exception ex) {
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
        LineChart<Number, Number> sparkline = ChartFactory.buildSparkline(new java.util.ArrayList<>(transactions), 60);
        sparkline.setMaxWidth(Double.MAX_VALUE);
        sparkline.setMaxHeight(Double.MAX_VALUE);
        VBox.setVgrow(sparkline, javafx.scene.layout.Priority.ALWAYS);
        sparklineContainer.getChildren().add(sparkline);
    }
}
