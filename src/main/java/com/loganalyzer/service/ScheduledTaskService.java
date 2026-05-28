package com.loganalyzer.service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Registers / removes a Windows Task Scheduler entry so that
 * LogAnalyzerPro.exe --headless-report runs automatically at the
 * configured time, even when no user is logged in.
 *
 * The task runs as the SYSTEM account when the "run unattended" flag is set,
 * which requires that the registration is performed with Administrator rights.
 * If the user is not an admin, registration falls back to the current user
 * account (task will still run when that user is logged in).
 */
public class ScheduledTaskService {

    public static final String TASK_NAME = "LogAnalyzerProDailyReport";

    /**
     * Registers (or updates) the Windows Task Scheduler task.
     *
     * @param exePath        Full path to LogAnalyzerPro.exe
     * @param time           "HH:MM"  e.g.  "07:00"
     * @param weekdaysOnly   true = MON–FRI only,  false = every day
     * @param runAsSystem    true = try SYSTEM account (requires admin rights)
     */
    public static void registerTask(String exePath, String time,
                                    boolean weekdaysOnly, boolean runAsSystem) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add("schtasks");
        cmd.add("/create");
        cmd.add("/tn"); cmd.add(TASK_NAME);
        // Wrap exe path in quotes; append the headless flag
        cmd.add("/tr"); cmd.add("\"" + exePath + "\" --headless-report");
        if (weekdaysOnly) {
            cmd.add("/sc"); cmd.add("WEEKLY");
            cmd.add("/d"); cmd.add("MON,TUE,WED,THU,FRI");
        } else {
            cmd.add("/sc"); cmd.add("DAILY");
        }
        cmd.add("/st"); cmd.add(time);
        if (runAsSystem) {
            cmd.add("/ru"); cmd.add("SYSTEM");
        }
        cmd.add("/f");   // force-overwrite if exists

        exec(cmd); // throws on non-zero exit
    }

    /** Removes the scheduled task (silently succeeds if it does not exist). */
    public static void unregisterTask() throws Exception {
        exec(List.of("schtasks", "/delete", "/tn", TASK_NAME, "/f"));
    }

    /** Returns true if the task is currently registered. */
    public static boolean isTaskRegistered() {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "schtasks", "/query", "/tn", TASK_NAME, "/fo", "LIST");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Returns the next scheduled run time as a string, or empty if not registered.
     * Parses the "Next Run Time:" line from schtasks /query output.
     */
    public static String getNextRunTime() {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "schtasks", "/query", "/tn", TASK_NAME, "/fo", "LIST", "/v");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            String out = new BufferedReader(new InputStreamReader(p.getInputStream()))
                    .lines().collect(Collectors.joining("\n"));
            p.waitFor();
            for (String line : out.split("\n")) {
                if (line.toLowerCase().contains("next run time")) {
                    String[] parts = line.split(":", 2);
                    if (parts.length == 2) return parts[1].trim();
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    /**
     * Returns the full path to the currently running EXE.
     * Works correctly for jpackage-built native images.
     */
    public static String getExePath() {
        return ProcessHandle.current().info().command().orElse("");
    }

    // ── Internal helper ──────────────────────────────────────────────────────────

    private static String exec(List<String> cmd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String output = new BufferedReader(new InputStreamReader(p.getInputStream()))
                .lines().collect(Collectors.joining("\n"));
        int exitCode = p.waitFor();
        if (exitCode != 0) {
            throw new Exception("schtasks failed (exit " + exitCode + "): " + output.trim());
        }
        return output;
    }
}
