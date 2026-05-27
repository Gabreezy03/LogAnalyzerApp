package com.loganalyzer.service;

import com.loganalyzer.model.SessionHistoryEntry;
import com.loganalyzer.util.PreferencesUtil;

import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public class SessionHistoryService {

    private static final String PREF_KEY = "sessionHistory";
    private static final int MAX_ENTRIES = 10;
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public List<SessionHistoryEntry> load() {
        List<SessionHistoryEntry> entries = new ArrayList<>();
        String raw = PreferencesUtil.getString(PREF_KEY, "");
        if (raw.isEmpty()) return entries;

        String[] parts = raw.split(",");
        for (String part : parts) {
            String[] fields = part.split("\\|");
            if (fields.length >= 3) {
                try {
                    String path = fields[0];
                    String dateTime = fields[1];
                    int count = Integer.parseInt(fields[2]);
                    entries.add(new SessionHistoryEntry(path, dateTime, count));
                } catch (Exception ignored) {}
            }
        }
        return entries;
    }

    public void record(File file, int transactionCount) {
        List<SessionHistoryEntry> existing = load();
        String dateTime = LocalDateTime.now().format(DT_FMT);
        SessionHistoryEntry newEntry = new SessionHistoryEntry(file.getAbsolutePath(), dateTime, transactionCount);

        // Prepend
        existing.add(0, newEntry);

        // Trim to max
        if (existing.size() > MAX_ENTRIES) {
            existing = existing.subList(0, MAX_ENTRIES);
        }

        save(existing);
    }

    public void clear() {
        PreferencesUtil.putString(PREF_KEY, "");
    }

    private void save(List<SessionHistoryEntry> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append(",");
            SessionHistoryEntry e = entries.get(i);
            sb.append(escapePipe(e.getFilePath()))
              .append("|")
              .append(escapePipe(e.getAnalyzedAt()))
              .append("|")
              .append(e.getTransactionCount());
        }
        PreferencesUtil.putString(PREF_KEY, sb.toString());
    }

    private String escapePipe(String s) {
        return s == null ? "" : s.replace("|", "_").replace(",", ";");
    }
}
