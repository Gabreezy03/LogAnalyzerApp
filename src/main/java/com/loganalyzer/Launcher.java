package com.loganalyzer;

/**
 * Entry-point wrapper for the fat-JAR / jpackage EXE.
 * <p>
 * The Java launcher refuses to start a class whose main method is declared on
 * a {@code javafx.application.Application} subclass when JavaFX is on the
 * <em>classpath</em> (fat JAR) rather than the module-path. It throws:
 * "Error: JavaFX runtime components are missing, and are required to run
 *  this application."
 * <p>
 * This class does NOT extend Application, so the launcher starts it without
 * complaint. It then delegates to {@link App#main(String[])} which calls
 * {@code Application.launch()} normally.
 */
public class Launcher {
    public static void main(String[] args) {
        // When invoked by Windows Task Scheduler (no display, no login needed):
        //   LogAnalyzerPro.exe --headless-report
        // Reads saved settings, analyses the log file, emails the report, exits.
        for (String arg : args) {
            if ("--headless-report".equals(arg)) {
                HeadlessReportRunner.run();
                return; // run() calls System.exit(); this is a safety net
            }
        }
        App.main(args);
    }
}
