package com.loganalyzer.util;
import java.util.prefs.Preferences;

public class PreferencesUtil {
    private static final Preferences PREFS = Preferences.userRoot().node("com/loganalyzer/app");
    public static String getString(String key, String def) { return PREFS.get(key, def); }
    public static void putString(String key, String val) { PREFS.put(key, val); }
    public static double getDouble(String key, double def) { return PREFS.getDouble(key, def); }
    public static void putDouble(String key, double val) { PREFS.putDouble(key, val); }
    public static int getInt(String key, int def) { return PREFS.getInt(key, def); }
    public static void putInt(String key, int val) { PREFS.putInt(key, val); }
    public static boolean getBoolean(String key, boolean def) { return PREFS.getBoolean(key, def); }
    public static void putBoolean(String key, boolean val) { PREFS.putBoolean(key, val); }
}
