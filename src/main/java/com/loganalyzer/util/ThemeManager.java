package com.loganalyzer.util;

import javafx.scene.Scene;

public class ThemeManager {
    private static String darkCss = null;

    private static String getDarkCss() {
        if (darkCss == null) {
            var url = ThemeManager.class.getResource("/com/loganalyzer/dark-theme.css");
            darkCss = url != null ? url.toExternalForm() : "";
        }
        return darkCss;
    }

    public static void applyDark(Scene scene) {
        String css = getDarkCss();
        if (!css.isEmpty() && !scene.getStylesheets().contains(css)) scene.getStylesheets().add(css);
    }

    public static void applyLight(Scene scene) { scene.getStylesheets().remove(getDarkCss()); }

    public static void toggle(Scene scene) { if (isDark(scene)) applyLight(scene); else applyDark(scene); }

    public static boolean isDark(Scene scene) { return scene.getStylesheets().contains(getDarkCss()); }
}
