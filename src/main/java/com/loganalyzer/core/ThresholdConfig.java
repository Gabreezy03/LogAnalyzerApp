package com.loganalyzer.core;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.Arrays;
import java.util.prefs.Preferences;

public class ThresholdConfig {
    private static final double[] DEFAULTS = {0.532, 5, 10, 15, 20, 25, 30, 60, 90};
    private final ObservableList<Double> thresholds = FXCollections.observableArrayList();

    public ThresholdConfig() {
        Preferences prefs = Preferences.userNodeForPackage(ThresholdConfig.class);
        String saved = prefs.get("thresholds", "");
        if (saved.isEmpty()) {
            for (double d : DEFAULTS) thresholds.add(d);
        } else {
            for (String s : saved.split(",")) {
                try { thresholds.add(Double.parseDouble(s.trim())); } catch (Exception ignored) {}
            }
        }
    }

    public ObservableList<Double> getObservableList() { return thresholds; }

    public double[] getThresholds() {
        double[] arr = new double[thresholds.size()];
        for (int i = 0; i < thresholds.size(); i++) arr[i] = thresholds.get(i);
        Arrays.sort(arr);
        return arr;
    }

    public void addThreshold(double value) {
        if (!thresholds.contains(value)) { thresholds.add(value); save(); }
    }

    public void removeThreshold(double value) { thresholds.remove(value); save(); }

    private void save() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < thresholds.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(thresholds.get(i));
        }
        Preferences.userNodeForPackage(ThresholdConfig.class).put("thresholds", sb.toString());
    }
}
