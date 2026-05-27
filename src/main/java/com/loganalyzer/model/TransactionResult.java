package com.loganalyzer.model;

public class TransactionResult {
    private String id;
    private double durationSeconds;
    private String startTime;
    private String endTime;

    public TransactionResult(String id, double durationSeconds, String startTime, String endTime) {
        this.id = id;
        this.durationSeconds = durationSeconds;
        this.startTime = startTime;
        this.endTime = endTime;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public double getDurationSeconds() {
        return durationSeconds;
    }

    public void setDurationSeconds(double durationSeconds) {
        this.durationSeconds = durationSeconds;
    }

    public String getStartTime() {
        return startTime;
    }

    public void setStartTime(String startTime) {
        this.startTime = startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public void setEndTime(String endTime) {
        this.endTime = endTime;
    }

    @Override
    public String toString() {
        return "TransactionResult{id='" + id + "', duration=" + durationSeconds + "s, start=" + startTime + ", end=" + endTime + "}";
    }
}
