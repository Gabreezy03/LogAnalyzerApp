package com.loganalyzer;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.service.ExportService;
import com.loganalyzer.util.PreferencesUtil;
import com.loganalyzer.util.SecurityUtil;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Runs a full log analysis and sends the email report with no UI.
 *
 * Two entry-points:
 *  • {@link #run()}          — called by {@link Launcher} via {@code --headless-report}.
 *                              Prints progress to stdout/stderr and calls System.exit().
 *  • {@link #runInProcess()} — called from within the running GUI ("Run Report Now" button).
 *                              Returns normally on success, throws on failure. Never calls System.exit().
 */
public class HeadlessReportRunner {

    private static final DateTimeFormatter DT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // ── CLI entry-point (Task Scheduler) ─────────────────────────────────────────

    /**
     * Full headless run. Reads settings from Java Preferences, analyses the log,
     * sends the email report, then calls {@code System.exit(0/1/2)}.
     * <p>
     * Exit codes:
     * <ul>
     *   <li>0 — success</li>
     *   <li>1 — configuration / validation error</li>
     *   <li>2 — analysis or send failure</li>
     * </ul>
     */
    public static void run() {
        log("=== Log Analyzer Pro — Scheduled Report (Headless) ===");
        try {
            execute(true);
            log("=== Done ===");
            System.exit(0);
        } catch (ConfigException e) {
            err(e.getMessage());
            System.exit(1);
        } catch (Exception e) {
            err("Failed: " + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(2);
        }
    }

    // ── In-process entry-point (GUI "Run Report Now" button) ─────────────────────

    /**
     * Runs the report in-process without calling {@code System.exit()}.
     * Suitable for calling from a background {@code Task} in the GUI.
     *
     * @throws ConfigException  if SMTP / file settings are not configured
     * @throws Exception        if analysis or email sending fails
     */
    public static void runInProcess() throws Exception {
        execute(false);
    }

    // ── Core logic ────────────────────────────────────────────────────────────────

    /**
     * @param verbose if true, prints progress to stdout (for CLI/Task Scheduler use).
     */
    private static void execute(boolean verbose) throws Exception {
        if (verbose) log("Loading settings from preferences store...");

        // ── Load all settings from persistent store ──────────────────────────────
        AppState appState = new AppState();
        appState.smtpHost.set(PreferencesUtil.getString("smtpHost", ""));
        String portStr = PreferencesUtil.getString("smtpPort", "25");
        try { appState.smtpPort.set(Integer.parseInt(portStr)); }
        catch (NumberFormatException ignored) { appState.smtpPort.set(25); }
        appState.smtpUser.set(PreferencesUtil.getString("smtpUser", ""));
        appState.smtpPassword.set(
                SecurityUtil.deobfuscate(PreferencesUtil.getString("smtpPassword", "")));
        appState.smtpFrom.set(PreferencesUtil.getString("smtpFrom", ""));
        appState.emailTo.set(PreferencesUtil.getString("emailTo", ""));
        appState.emailCc.set(PreferencesUtil.getString("emailCc", ""));
        appState.emailSslEnabled.set(PreferencesUtil.getBoolean("emailSsl", false));

        String logFilePath = PreferencesUtil.getString("scheduledLogFile", "");

        // ── Validate ─────────────────────────────────────────────────────────────
        if (appState.smtpHost.get().isBlank()) {
            throw new ConfigException(
                    "SMTP host not configured. Open the app → Settings → Email / SMTP Settings.");
        }
        if (appState.emailTo.get().isBlank()) {
            throw new ConfigException(
                    "Recipient (To) not configured. Open the app → Settings → Email / SMTP Settings.");
        }
        if (logFilePath.isBlank()) {
            throw new ConfigException(
                    "No log file configured for scheduled reports. "
                    + "Open the app → Settings → Scheduled Email Reports → select a Log File.");
        }

        File logFile = new File(logFilePath);
        if (!logFile.exists()) {
            throw new ConfigException("Log file not found: " + logFilePath);
        }

        // ── Analyse ──────────────────────────────────────────────────────────────
        if (verbose) {
            log("Analyzing: " + logFile.getAbsolutePath()
                    + "  (" + String.format("%,d", logFile.length() / 1024) + " KB)");
        }

        LogAnalyzer analyzer = new LogAnalyzer(appState.thresholdConfig);
        AnalysisResult result = analyzer.analyze(logFile, pct -> {
            if (verbose && pct % 10 == 0) {
                System.out.print(pct + "% ");
                System.out.flush();
            }
        });
        if (verbose) System.out.println();

        if (verbose) {
            log("Analysis done — " + result.transactions.size() + " transactions | "
                    + result.errorLineCount + " errors | " + result.warnLineCount + " warnings | "
                    + String.format("%,d", result.totalLinesRead) + " lines");
        }

        // ── Send email ───────────────────────────────────────────────────────────
        ExportService exportService = new ExportService();
        exportService.exportEmail(result, appState);
        if (verbose) log("Report sent to: " + appState.emailTo.get());
    }

    // ── Logging helpers ───────────────────────────────────────────────────────────

    private static void log(String msg) {
        System.out.println("[" + LocalDateTime.now().format(DT) + "] " + msg);
    }

    private static void err(String msg) {
        System.err.println("[" + LocalDateTime.now().format(DT) + "] ERROR: " + msg);
    }

    // ── Exception types ───────────────────────────────────────────────────────────

    /** Thrown when SMTP / file settings are missing or invalid. */
    public static class ConfigException extends Exception {
        public ConfigException(String message) { super(message); }
    }
}
