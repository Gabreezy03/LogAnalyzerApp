package com.loganalyzer.service;

import com.loganalyzer.model.LogFormat;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Detects the structure of a log file by sampling its first N lines and matching
 * against a library of known patterns. Returns a LogFormat describing the best match.
 */
public class LogFormatDetector {

    private static final int SAMPLE_SIZE = 200;

    // ── Candidate patterns ──────────────────────────────────────────────────────

    // Current app: "12:34:56.789 - INFO - About to process - <123> -"
    private static final Pattern CUSTOM_APP = Pattern.compile(
            "(\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+-\\s+(INFO|ERROR|WARN|DEBUG)\\s+-\\s+" +
            "(About to process|Finished processing).*"
    );

    // Log4j / Logback: "2024-01-15 12:34:56,789 [main] INFO  com.example.Foo - msg"
    private static final Pattern LOG4J = Pattern.compile(
            "(\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}[,.]\\d{3})\\s+" +
            "\\[([^\\]]+)\\]\\s+(TRACE|DEBUG|INFO|WARN|ERROR|FATAL)\\s+[\\w.$]+\\s+-\\s+(.*)"
    );

    // Spring Boot: "2024-01-15 12:34:56.789  INFO 1234 --- [main] c.e.Foo : msg"
    private static final Pattern SPRING_BOOT = Pattern.compile(
            "(\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+" +
            "(TRACE|DEBUG|INFO|WARN|ERROR)\\s+\\d+\\s+---\\s+\\[([^\\]]+)\\]\\s+[\\w.$]+\\s+:\\s+(.*)"
    );

    // Apache / nginx access: 127.0.0.1 - - [10/Oct/2000:13:55:36 -0700] "GET /path HTTP/1.1" 200 2326
    private static final Pattern APACHE_ACCESS = Pattern.compile(
            "(\\d+\\.\\d+\\.\\d+\\.\\d+)\\s+\\S+\\s+\\S+\\s+" +
            "\\[(\\d{2}/\\w{3}/\\d{4}:\\d{2}:\\d{2}:\\d{2}[^\\]]+)\\]\\s+" +
            "\"(\\w+)\\s+([^\"]*)\"\\s+(\\d{3})\\s+(\\d+|-)"
    );

    // nginx error: "2024/01/15 12:34:56 [error] 1234#5678: *9 message"
    private static final Pattern NGINX_ERROR = Pattern.compile(
            "(\\d{4}/\\d{2}/\\d{2}\\s+\\d{2}:\\d{2}:\\d{2})\\s+" +
            "\\[(debug|info|notice|warn|error|crit|alert|emerg)\\]\\s+\\d+#\\d+:.*"
    );

    // Syslog: "Jan 15 12:34:56 hostname process[pid]: message"
    private static final Pattern SYSLOG = Pattern.compile(
            "(\\w{3}\\s+\\d{1,2}\\s+\\d{2}:\\d{2}:\\d{2})\\s+(\\S+)\\s+(\\S+):\\s+(.*)"
    );

    // JSON log: {"timestamp":"...","level":"...","message":"..."}
    private static final Pattern JSON_LOG = Pattern.compile(
            "\\{\\s*\"(timestamp|time|@timestamp|ts)\"\\s*:\\s*\"([^\"]+)\".*" +
            "\"(level|severity|log\\.level)\"\\s*:\\s*\"([^\"]+)\".*"
    );

    // Generic fallback: ISO timestamp + level keyword anywhere on the line
    private static final Pattern GENERIC = Pattern.compile(
            "(\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}).*?" +
            "(TRACE|DEBUG|INFO|WARN(?:ING)?|ERROR|FATAL|CRITICAL).*"
    );

    // ── Public API ───────────────────────────────────────────────────────────────

    public LogFormat detect(File file) {
        List<String> sample = readSample(file);
        if (sample.isEmpty()) return unknown();

        Map<String, int[]> scores = new LinkedHashMap<>();
        for (String key : new String[]{"CUSTOM_APP", "LOG4J", "SPRING_BOOT",
                "APACHE_ACCESS", "NGINX_ERROR", "SYSLOG", "JSON_LOG", "GENERIC"}) {
            scores.put(key, new int[]{0});
        }

        int nonBlank = 0;
        for (String line : sample) {
            if (line.isBlank()) continue;
            nonBlank++;
            if (CUSTOM_APP.matcher(line).find())     scores.get("CUSTOM_APP")[0]++;
            if (LOG4J.matcher(line).find())          scores.get("LOG4J")[0]++;
            if (SPRING_BOOT.matcher(line).find())    scores.get("SPRING_BOOT")[0]++;
            if (APACHE_ACCESS.matcher(line).find())  scores.get("APACHE_ACCESS")[0]++;
            if (NGINX_ERROR.matcher(line).find())    scores.get("NGINX_ERROR")[0]++;
            if (SYSLOG.matcher(line).find())         scores.get("SYSLOG")[0]++;
            if (JSON_LOG.matcher(line).find())       scores.get("JSON_LOG")[0]++;
            if (GENERIC.matcher(line).find())        scores.get("GENERIC")[0]++;
        }

        String best = scores.entrySet().stream()
                .max(Comparator.comparingInt(e -> e.getValue()[0]))
                .map(Map.Entry::getKey)
                .orElse("GENERIC");

        int bestScore = scores.get(best)[0];
        if (bestScore == 0) return unknown();

        double confidence = nonBlank > 0 ? Math.min(1.0, (double) bestScore / nonBlank) : 0.0;

        String sampleLine = sample.stream()
                .filter(l -> !l.isBlank() && matches(l, best))
                .findFirst()
                .orElse("");

        return build(best, confidence, sampleLine);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    private boolean matches(String line, String key) {
        return switch (key) {
            case "CUSTOM_APP"    -> CUSTOM_APP.matcher(line).find();
            case "LOG4J"         -> LOG4J.matcher(line).find();
            case "SPRING_BOOT"   -> SPRING_BOOT.matcher(line).find();
            case "APACHE_ACCESS" -> APACHE_ACCESS.matcher(line).find();
            case "NGINX_ERROR"   -> NGINX_ERROR.matcher(line).find();
            case "SYSLOG"        -> SYSLOG.matcher(line).find();
            case "JSON_LOG"      -> JSON_LOG.matcher(line).find();
            default              -> GENERIC.matcher(line).find();
        };
    }

    private LogFormat build(String key, double confidence, String sampleLine) {
        return switch (key) {
            case "CUSTOM_APP" -> new LogFormat(
                    LogFormat.FormatType.CUSTOM_APP,
                    "Custom App Format",
                    "HH:mm:ss.SSS - LEVEL - action - <txId>  (full transaction pairing supported)",
                    CUSTOM_APP, confidence, sampleLine, 1, 2, 3, true
            );
            case "LOG4J" -> new LogFormat(
                    LogFormat.FormatType.LOG4J_LOGBACK,
                    "Log4j / Logback",
                    "yyyy-MM-dd HH:mm:ss,SSS [thread] LEVEL class - message",
                    LOG4J, confidence, sampleLine, 1, 3, 4, false
            );
            case "SPRING_BOOT" -> new LogFormat(
                    LogFormat.FormatType.SPRING_BOOT,
                    "Spring Boot",
                    "yyyy-MM-dd HH:mm:ss.SSS  LEVEL pid --- [thread] class : message",
                    SPRING_BOOT, confidence, sampleLine, 1, 2, 4, false
            );
            case "APACHE_ACCESS" -> new LogFormat(
                    LogFormat.FormatType.APACHE_HTTP,
                    "Apache / nginx Access Log",
                    "ip - user [dd/Mon/yyyy:HH:mm:ss zone] \"METHOD path\" status bytes",
                    APACHE_ACCESS, confidence, sampleLine, 2, -1, 3, false
            );
            case "NGINX_ERROR" -> new LogFormat(
                    LogFormat.FormatType.NGINX_ERROR,
                    "nginx Error Log",
                    "yyyy/MM/dd HH:mm:ss [level] pid#tid: message",
                    NGINX_ERROR, confidence, sampleLine, 1, 2, -1, false
            );
            case "SYSLOG" -> new LogFormat(
                    LogFormat.FormatType.SYSLOG,
                    "Syslog",
                    "Mon dd HH:mm:ss host process[pid]: message",
                    SYSLOG, confidence, sampleLine, 1, -1, 4, false
            );
            case "JSON_LOG" -> new LogFormat(
                    LogFormat.FormatType.JSON_LOG,
                    "JSON Structured Log",
                    "JSON lines with timestamp, level, and message fields",
                    JSON_LOG, confidence, sampleLine, 2, 4, -1, false
            );
            default -> new LogFormat(
                    LogFormat.FormatType.GENERIC,
                    "Generic Log",
                    "ISO timestamp + log-level keyword pattern",
                    GENERIC, confidence, sampleLine, 1, 2, -1, false
            );
        };
    }

    private List<String> readSample(File file) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = r.readLine()) != null && lines.size() < SAMPLE_SIZE) {
                lines.add(line);
            }
        } catch (IOException ignored) {}
        return lines;
    }

    private LogFormat unknown() {
        return new LogFormat(
                LogFormat.FormatType.UNKNOWN,
                "Unknown / Empty",
                "Could not detect log format — file may be empty or use an unsupported structure",
                Pattern.compile(".*"), 0.0, "", -1, -1, -1, false
        );
    }
}
