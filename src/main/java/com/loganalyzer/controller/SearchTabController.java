package com.loganalyzer.controller;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.TransactionResult;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.util.Duration;

import java.net.URL;
import java.text.DecimalFormat;
import java.util.ResourceBundle;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class SearchTabController implements Initializable {

    @FXML private TextField idSearchField;
    @FXML private TextField timeFromField;
    @FXML private TextField timeToField;
    @FXML private Spinner<Integer> minDurationSpinner;
    @FXML private Spinner<Integer> maxDurationSpinner;
    @FXML private CheckBox regexCheckBox;
    @FXML private Label matchCountLabel;
    @FXML private Label regexErrorLabel;
    @FXML private TableView<TransactionResult> searchResultsTable;
    @FXML private TableColumn<TransactionResult, Integer> sRankCol;
    @FXML private TableColumn<TransactionResult, String> sIdCol;
    @FXML private TableColumn<TransactionResult, String> sDurationCol;
    @FXML private TableColumn<TransactionResult, String> sStartCol;
    @FXML private TableColumn<TransactionResult, String> sEndCol;

    private AppState appState;
    private MainController mainController;
    private FilteredList<TransactionResult> filteredList;
    private final PauseTransition debounce = new PauseTransition(Duration.millis(300));
    private static final DecimalFormat DF = new DecimalFormat("#,##0.000");

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        setupTable();
        debounce.setOnFinished(e -> applyFilter());
    }

    public void setAppState(AppState appState) {
        this.appState = appState;

        // Create a filtered list backed by the shared transactions list
        filteredList = new FilteredList<>(appState.allTransactions, p -> true);
        searchResultsTable.setItems(filteredList);

        // Update match count when filtered list changes
        filteredList.addListener((javafx.collections.ListChangeListener<TransactionResult>) c ->
                Platform.runLater(() -> matchCountLabel.setText(filteredList.size() + " matches")));

        // Set up listeners to trigger debounced filter
        idSearchField.textProperty().addListener((obs, o, n) -> debounce.playFromStart());
        regexCheckBox.selectedProperty().addListener((obs, o, n) -> debounce.playFromStart());
        timeFromField.textProperty().addListener((obs, o, n) -> debounce.playFromStart());
        timeToField.textProperty().addListener((obs, o, n) -> debounce.playFromStart());

        // Spinner listeners
        minDurationSpinner.valueProperty().addListener((obs, o, n) -> debounce.playFromStart());
        maxDurationSpinner.valueProperty().addListener((obs, o, n) -> debounce.playFromStart());
    }

    public void setMainController(MainController mainController) {
        this.mainController = mainController;
    }

    private void setupTable() {
        sRankCol.setCellValueFactory(data -> {
            int index = searchResultsTable.getItems().indexOf(data.getValue()) + 1;
            return new ReadOnlyObjectWrapper<>(index);
        });
        sIdCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getId()));
        sDurationCol.setCellValueFactory(data ->
                new SimpleStringProperty(DF.format(data.getValue().getDurationSeconds())));
        sStartCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getStartTime()));
        sEndCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue().getEndTime()));

        // Row coloring by duration
        searchResultsTable.setRowFactory(tv -> new TableRow<TransactionResult>() {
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

        // Context menu: Copy Transaction ID
        ContextMenu contextMenu = new ContextMenu();
        MenuItem copyIdItem = new MenuItem("Copy Transaction ID");
        copyIdItem.setOnAction(e -> {
            TransactionResult selected = searchResultsTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                ClipboardContent content = new ClipboardContent();
                content.putString(selected.getId());
                Clipboard.getSystemClipboard().setContent(content);
            }
        });
        contextMenu.getItems().add(copyIdItem);
        searchResultsTable.setContextMenu(contextMenu);
    }

    private void applyFilter() {
        if (filteredList == null) return;

        regexErrorLabel.setText("");
        String idText = idSearchField.getText().trim();
        boolean useRegex = regexCheckBox.isSelected();

        int minDur = minDurationSpinner.getValue() != null ? minDurationSpinner.getValue() : 0;
        int maxDur = maxDurationSpinner.getValue() != null ? maxDurationSpinner.getValue() : 99999;

        String fromStr = timeFromField.getText().trim();
        String toStr = timeToField.getText().trim();

        Pattern idPattern = null;
        if (!idText.isEmpty() && useRegex) {
            try {
                idPattern = Pattern.compile(idText, Pattern.CASE_INSENSITIVE);
                regexErrorLabel.setText("");
            } catch (PatternSyntaxException ex) {
                regexErrorLabel.setText("Invalid regex: " + ex.getDescription());
                filteredList.setPredicate(p -> true);
                return;
            }
        }

        final Pattern finalPattern = idPattern;

        Predicate<TransactionResult> predicate = tx -> {
            // ID filter
            if (!idText.isEmpty()) {
                if (useRegex && finalPattern != null) {
                    if (!finalPattern.matcher(tx.getId()).find()) return false;
                } else {
                    if (!tx.getId().toLowerCase().contains(idText.toLowerCase())) return false;
                }
            }

            // Duration filter
            double dur = tx.getDurationSeconds();
            if (dur < minDur || dur > maxDur) return false;

            // Time from filter
            if (!fromStr.isEmpty()) {
                String startTime = tx.getStartTime();
                if (startTime != null && startTime.compareTo(fromStr) < 0) return false;
            }

            // Time to filter
            if (!toStr.isEmpty()) {
                String startTime = tx.getStartTime();
                if (startTime != null && startTime.compareTo(toStr) > 0) return false;
            }

            return true;
        };

        filteredList.setPredicate(predicate);
        matchCountLabel.setText(filteredList.size() + " matches");
    }

    @FXML
    private void onClearFilters() {
        idSearchField.clear();
        timeFromField.clear();
        timeToField.clear();
        regexCheckBox.setSelected(false);
        regexErrorLabel.setText("");
        if (minDurationSpinner.getValueFactory() != null)
            minDurationSpinner.getValueFactory().setValue(0);
        if (maxDurationSpinner.getValueFactory() != null)
            maxDurationSpinner.getValueFactory().setValue(99999);
        if (filteredList != null) {
            filteredList.setPredicate(p -> true);
            matchCountLabel.setText(filteredList.size() + " matches");
        }
    }
}
