package com.loganalyzer.model;

import java.util.regex.Pattern;

public class LogFormat {

    public enum FormatType {
        CUSTOM_APP,
        LOG4J_LOGBACK,
        SPRING_BOOT,
        APACHE_HTTP,
        NGINX_ACCESS,
        NGINX_ERROR,
        SYSLOG,
        JSON_LOG,
        GENERIC,
        UNKNOWN
    }

    public final FormatType type;
    public final String name;
    public final String description;
    public final Pattern linePattern;
    public final double confidence;
    public final String sampleLine;
    public final int timestampGroupIndex;
    public final int levelGroupIndex;
    public final int messageGroupIndex;
    public final boolean supportsTransactionPairing;

    public LogFormat(FormatType type, String name, String description, Pattern linePattern,
                     double confidence, String sampleLine,
                     int timestampGroupIndex, int levelGroupIndex, int messageGroupIndex,
                     boolean supportsTransactionPairing) {
        this.type = type;
        this.name = name;
        this.description = description;
        this.linePattern = linePattern;
        this.confidence = confidence;
        this.sampleLine = sampleLine;
        this.timestampGroupIndex = timestampGroupIndex;
        this.levelGroupIndex = levelGroupIndex;
        this.messageGroupIndex = messageGroupIndex;
        this.supportsTransactionPairing = supportsTransactionPairing;
    }

    @Override
    public String toString() {
        return name + " (" + (int) (confidence * 100) + "% confidence)";
    }
}
