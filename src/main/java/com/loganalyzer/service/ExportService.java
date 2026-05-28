package com.loganalyzer.service;

import com.loganalyzer.core.AppState;
import com.loganalyzer.model.AnalysisResult;
import com.loganalyzer.model.TransactionResult;
import jakarta.mail.*;
import jakarta.mail.internet.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import com.loganalyzer.util.SecurityUtil;

import java.io.*;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.util.*;

public class ExportService {

    private static final DecimalFormat DF = new DecimalFormat("#,##0.000");
    private static final DecimalFormat DF_PCT = new DecimalFormat("0.0");

    // -------------------------------------------------------------------------
    // CSV Export
    // -------------------------------------------------------------------------

    public void exportCsv(AnalysisResult result, File outputFile) throws IOException {
        try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter(outputFile)))) {
            // ── Source info ──────────────────────────────────────────────────────
            writer.println("=== SOURCE INFORMATION ===");
            writer.println("File," + (result.sourceFile != null ? result.sourceFile.getName() : "N/A"));
            writer.println("Full Path," + (result.sourceFile != null ? result.sourceFile.getAbsolutePath() : "N/A"));
            writer.println("Server Name," + (result.serverName != null ? result.serverName : "N/A"));
            writer.println("Report Generated," + java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            writer.println();

            // ── Log level counts ─────────────────────────────────────────────────
            writer.println("=== LOG LEVEL COUNTS ===");
            writer.println("Error Lines Count," + result.errorLineCount);
            writer.println("Warn Lines Count," + result.warnLineCount);
            writer.println();

            writer.println("=== SUMMARY ===");
            writer.println("Total Transactions," + result.transactions.size());
            writer.println("Average Duration (s)," + DF.format(result.avgSeconds));
            writer.println("Min Duration (s)," + DF.format(result.minSeconds));
            writer.println("Max Duration (s)," + DF.format(result.maxSeconds));
            writer.println("P50 (s)," + DF.format(result.p50));
            writer.println("P90 (s)," + DF.format(result.p90));
            writer.println("P95 (s)," + DF.format(result.p95));
            writer.println("P99 (s)," + DF.format(result.p99));
            writer.println("Std Dev (s)," + DF.format(result.stdDevSeconds));
            writer.println("Unmatched Count," + result.unmatchedCount);
            writer.println("Anomaly Count," + result.anomalies.size());
            writer.println("Duplicate ID Count," + result.duplicateIds.size());
            writer.println();

            writer.println("=== THRESHOLD ANALYSIS ===");
            writer.println("Threshold,Exceeded Count,% of Total");
            int total = result.transactions.size();
            for (Map.Entry<String, Long> entry : result.thresholdCounts.entrySet()) {
                long count = entry.getValue();
                double pct = total > 0 ? (count * 100.0 / total) : 0.0;
                writer.println("> " + entry.getKey() + "," + count + "," + DF_PCT.format(pct) + "%");
            }
            writer.println();

            writer.println("=== PERCENTILE SUMMARY ===");
            writer.println("Percentile,Value (s)");
            writer.println("P50," + DF.format(result.p50));
            writer.println("P90," + DF.format(result.p90));
            writer.println("P95," + DF.format(result.p95));
            writer.println("P99," + DF.format(result.p99));
            writer.println();

            writer.println("=== DETAILED BREAKDOWN — HOURLY ACTIVITY ===");
            writer.println("Hour,Transactions,Errors,Error Rate %");
            for (int h = 0; h < 24; h++) {
                long txC  = result.hourlyTransactionCounts.getOrDefault(h, 0L);
                long errC = result.hourlyErrorCounts.getOrDefault(h, 0L);
                if (txC == 0 && errC == 0) continue;
                double errRate = txC > 0 ? (errC * 100.0 / txC) : 0.0;
                writer.println(String.format("%02d:00-%02d:59,%d,%d,%s%%", h, h, txC, errC, DF_PCT.format(errRate)));
            }
            writer.println();

            writer.println("=== ALL TRANSACTIONS (sorted by duration desc) ===");
            writer.println("Rank,Transaction ID,Duration (s),Start Time,End Time");
            List<TransactionResult> sorted = new ArrayList<>(result.transactions);
            sorted.sort((a, b) -> Double.compare(b.getDurationSeconds(), a.getDurationSeconds()));
            int rank = 1;
            for (TransactionResult t : sorted) {
                writer.println(rank++ + "," + t.getId() + "," + DF.format(t.getDurationSeconds())
                        + "," + t.getStartTime() + "," + t.getEndTime());
            }
        }
    }

    // -------------------------------------------------------------------------
    // Excel Export
    // -------------------------------------------------------------------------

    public void exportExcel(AnalysisResult result, File outputFile) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            // Sheet 1: Summary
            Sheet summarySheet = workbook.createSheet("Summary");
            String[][] summaryData = {
                    {"Metric", "Value"},
                    {"Total Transactions", String.valueOf(result.transactions.size())},
                    {"Average Duration (s)", DF.format(result.avgSeconds)},
                    {"Min Duration (s)", DF.format(result.minSeconds)},
                    {"Max Duration (s)", DF.format(result.maxSeconds)},
                    {"P50 (s)", DF.format(result.p50)},
                    {"P90 (s)", DF.format(result.p90)},
                    {"P95 (s)", DF.format(result.p95)},
                    {"P99 (s)", DF.format(result.p99)},
                    {"Std Dev (s)", DF.format(result.stdDevSeconds)},
                    {"Unmatched Count", String.valueOf(result.unmatchedCount)},
                    {"Anomaly Count", String.valueOf(result.anomalies.size())},
                    {"Duplicate ID Count", String.valueOf(result.duplicateIds.size())}
            };
            for (int i = 0; i < summaryData.length; i++) {
                Row row = summarySheet.createRow(i);
                Cell c0 = row.createCell(0);
                Cell c1 = row.createCell(1);
                c0.setCellValue(summaryData[i][0]);
                c1.setCellValue(summaryData[i][1]);
                if (i == 0) {
                    c0.setCellStyle(headerStyle);
                    c1.setCellStyle(headerStyle);
                }
            }
            summarySheet.autoSizeColumn(0);
            summarySheet.autoSizeColumn(1);

            // Sheet 2: Threshold Analysis
            Sheet thresholdSheet = workbook.createSheet("Threshold Analysis");
            Row threshHeaderRow = thresholdSheet.createRow(0);
            String[] threshHeaders = {"Threshold", "Exceeded Count", "% of Total"};
            for (int i = 0; i < threshHeaders.length; i++) {
                Cell cell = threshHeaderRow.createCell(i);
                cell.setCellValue(threshHeaders[i]);
                cell.setCellStyle(headerStyle);
            }
            int total = result.transactions.size();
            int rowIdx = 1;
            for (Map.Entry<String, Long> entry : result.thresholdCounts.entrySet()) {
                Row row = thresholdSheet.createRow(rowIdx++);
                long count = entry.getValue();
                double pct = total > 0 ? (count * 100.0 / total) : 0.0;
                row.createCell(0).setCellValue("> " + entry.getKey());
                row.createCell(1).setCellValue(count);
                row.createCell(2).setCellValue(DF_PCT.format(pct) + "%");
            }
            thresholdSheet.autoSizeColumn(0);
            thresholdSheet.autoSizeColumn(1);
            thresholdSheet.autoSizeColumn(2);

            // Sheet 3: All Transactions (sorted by duration desc)
            Sheet txSheet = workbook.createSheet("All Transactions");
            Row txHeaderRow = txSheet.createRow(0);
            String[] txHeaders = {"Rank", "Transaction ID", "Duration (s)", "Start Time", "End Time"};
            for (int i = 0; i < txHeaders.length; i++) {
                Cell cell = txHeaderRow.createCell(i);
                cell.setCellValue(txHeaders[i]);
                cell.setCellStyle(headerStyle);
            }
            List<TransactionResult> sorted = new ArrayList<>(result.transactions);
            sorted.sort((a, b) -> Double.compare(b.getDurationSeconds(), a.getDurationSeconds()));
            int rank = 1;
            for (TransactionResult t : sorted) {
                Row row = txSheet.createRow(rank);
                row.createCell(0).setCellValue(rank);
                row.createCell(1).setCellValue(t.getId());
                row.createCell(2).setCellValue(DF.format(t.getDurationSeconds()));
                row.createCell(3).setCellValue(t.getStartTime());
                row.createCell(4).setCellValue(t.getEndTime());
                rank++;
            }
            for (int i = 0; i < txHeaders.length; i++) txSheet.autoSizeColumn(i);

            try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                workbook.write(fos);
            }
        }
    }

    // -------------------------------------------------------------------------
    // PDF Export
    // -------------------------------------------------------------------------

    public void exportPdf(AnalysisResult result, File outputFile) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font boldFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font normalFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            final float margin = 50f;
            final float lineHeight = 16f;
            final float pageHeight = PDRectangle.A4.getHeight();
            final float bottomMargin = margin;

            // Helper to add a new page and open a fresh content stream
            // We use a list to hold mutable state across calls
            final PDPage[] currentPage = {new PDPage(PDRectangle.A4)};
            doc.addPage(currentPage[0]);
            final PDPageContentStream[] csHolder = {new PDPageContentStream(doc, currentPage[0])};
            final float[] y = {pageHeight - margin};

            // Inner helper: ensure there is enough space, else create new page
            Runnable checkNewPage = () -> {
                if (y[0] < bottomMargin + lineHeight) {
                    try {
                        csHolder[0].close();
                    } catch (Exception ignored) {}
                    PDPage newPage = new PDPage(PDRectangle.A4);
                    doc.addPage(newPage);
                    currentPage[0] = newPage;
                    try {
                        csHolder[0] = new PDPageContentStream(doc, newPage);
                    } catch (Exception ex) {
                        throw new RuntimeException(ex);
                    }
                    y[0] = pageHeight - margin;
                }
            };

            // Draw bold line
            DrawLine drawBold = (text, xOff) -> {
                checkNewPage.run();
                csHolder[0].beginText();
                csHolder[0].setFont(boldFont, 10);
                csHolder[0].newLineAtOffset(xOff, y[0]);
                csHolder[0].showText(text);
                csHolder[0].endText();
            };

            // Draw normal line
            DrawLine drawNormal = (text, xOff) -> {
                checkNewPage.run();
                csHolder[0].beginText();
                csHolder[0].setFont(normalFont, 10);
                csHolder[0].newLineAtOffset(xOff, y[0]);
                csHolder[0].showText(text);
                csHolder[0].endText();
            };

            try {
                // Title
                checkNewPage.run();
                csHolder[0].beginText();
                csHolder[0].setFont(boldFont, 18);
                csHolder[0].newLineAtOffset(margin, y[0]);
                csHolder[0].showText("Log Analyzer Report");
                csHolder[0].endText();
                y[0] -= lineHeight * 2;

                // Summary section header
                checkNewPage.run();
                csHolder[0].beginText();
                csHolder[0].setFont(boldFont, 13);
                csHolder[0].newLineAtOffset(margin, y[0]);
                csHolder[0].showText("Summary");
                csHolder[0].endText();
                y[0] -= lineHeight;

                String[][] summaryRows = {
                        {"Total Transactions:", String.valueOf(result.transactions.size())},
                        {"Average Duration:", DF.format(result.avgSeconds) + "s"},
                        {"Min Duration:", DF.format(result.minSeconds) + "s"},
                        {"Max Duration:", DF.format(result.maxSeconds) + "s"},
                        {"P50:", DF.format(result.p50) + "s"},
                        {"P90:", DF.format(result.p90) + "s"},
                        {"P95:", DF.format(result.p95) + "s"},
                        {"P99:", DF.format(result.p99) + "s"},
                        {"Std Dev:", DF.format(result.stdDevSeconds) + "s"},
                        {"Unmatched Count:", String.valueOf(result.unmatchedCount)},
                        {"Anomalies:", String.valueOf(result.anomalies.size())},
                        {"Duplicate IDs:", String.valueOf(result.duplicateIds.size())}
                };
                for (String[] row : summaryRows) {
                    checkNewPage.run();
                    drawBold.draw(row[0], margin);
                    drawNormal.draw(row[1], margin + 140);
                    y[0] -= lineHeight;
                }

                y[0] -= lineHeight;

                // Threshold Analysis section header
                checkNewPage.run();
                csHolder[0].beginText();
                csHolder[0].setFont(boldFont, 13);
                csHolder[0].newLineAtOffset(margin, y[0]);
                csHolder[0].showText("Threshold Analysis");
                csHolder[0].endText();
                y[0] -= lineHeight;

                // Table header row
                checkNewPage.run();
                drawBold.draw("Threshold", margin);
                drawBold.draw("Exceeded", margin + 120);
                drawBold.draw("% of Total", margin + 200);
                y[0] -= lineHeight;

                int total = result.transactions.size();
                for (Map.Entry<String, Long> entry : result.thresholdCounts.entrySet()) {
                    checkNewPage.run();
                    long count = entry.getValue();
                    double pct = total > 0 ? (count * 100.0 / total) : 0.0;
                    drawNormal.draw("> " + entry.getKey(), margin);
                    drawNormal.draw(String.valueOf(count), margin + 120);
                    drawNormal.draw(DF_PCT.format(pct) + "%", margin + 200);
                    y[0] -= lineHeight;
                }

                y[0] -= lineHeight;

                // Top 10 slowest transactions
                checkNewPage.run();
                csHolder[0].beginText();
                csHolder[0].setFont(boldFont, 13);
                csHolder[0].newLineAtOffset(margin, y[0]);
                csHolder[0].showText("Top 10 Slowest Transactions");
                csHolder[0].endText();
                y[0] -= lineHeight;

                float[] colX = {margin, margin + 35, margin + 120, margin + 220, margin + 320};
                String[] txHeaders = {"Rank", "Transaction ID", "Duration (s)", "Start", "End"};
                checkNewPage.run();
                for (int i = 0; i < txHeaders.length; i++) {
                    drawBold.draw(txHeaders[i], colX[i]);
                }
                y[0] -= lineHeight;

                List<TransactionResult> sorted = new ArrayList<>(result.transactions);
                sorted.sort((a, b) -> Double.compare(b.getDurationSeconds(), a.getDurationSeconds()));
                int rank = 1;
                for (TransactionResult t : sorted.subList(0, Math.min(10, sorted.size()))) {
                    checkNewPage.run();
                    String tid = t.getId().length() > 12 ? t.getId().substring(0, 12) : t.getId();
                    String st = t.getStartTime().length() > 12 ? t.getStartTime().substring(0, 12) : t.getStartTime();
                    String et = t.getEndTime().length() > 12 ? t.getEndTime().substring(0, 12) : t.getEndTime();
                    String[] vals = {String.valueOf(rank++), tid, DF.format(t.getDurationSeconds()), st, et};
                    for (int i = 0; i < vals.length; i++) {
                        drawNormal.draw(vals[i], colX[i]);
                    }
                    y[0] -= lineHeight;
                }

            } finally {
                csHolder[0].close();
            }

            doc.save(outputFile);
        }
    }

    // -------------------------------------------------------------------------
    // Email Export
    // -------------------------------------------------------------------------

    /**
     * Sends an analysis report email with an HTML body and CSV attachment.
     * Reads all SMTP settings (host, port, user, password, to, cc, ssl) from AppState.
     */
    public void exportEmail(AnalysisResult result, AppState appState) throws Exception {
        if (appState.smtpHost.get().isBlank()) throw new Exception("SMTP host is not configured.");

        // Sanitize addresses to prevent email header injection
        String to = SecurityUtil.sanitizeEmailList(appState.emailTo.get());
        String cc = SecurityUtil.sanitizeEmailList(appState.emailCc.get());
        if (to.isBlank()) throw new Exception("Recipient address (To) is not configured.");

        Session session = buildSmtpSession(appState);
        String fromAddress = resolveFromAddress(appState);

        File tempCsv = File.createTempFile("log_analysis_", ".csv");
        tempCsv.deleteOnExit();
        exportCsv(result, tempCsv);

        Message message = new MimeMessage(session);
        message.setFrom(new InternetAddress(fromAddress));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
        if (cc != null && !cc.isBlank()) {
            message.setRecipients(Message.RecipientType.CC, InternetAddress.parse(cc));
        }
        String fileName = result.sourceFile != null ? result.sourceFile.getName() : "Unknown";
        message.setSubject("Log Analyzer Report — " + fileName + " — " + LocalDate.now() +
                " | " + result.transactions.size() + " tx | " + result.errorLineCount + " errors");

        MimeMultipart multipart = new MimeMultipart("mixed");

        // HTML body
        MimeBodyPart bodyPart = new MimeBodyPart();
        bodyPart.setContent(buildHtmlBody(result), "text/html; charset=UTF-8");
        multipart.addBodyPart(bodyPart);

        // CSV attachment
        MimeBodyPart attachPart = new MimeBodyPart();
        attachPart.attachFile(tempCsv);
        attachPart.setFileName("log_analysis_" + LocalDate.now() + ".csv");
        multipart.addBodyPart(attachPart);

        message.setContent(multipart);
        Transport.send(message);
    }

    /**
     * Sends a plain-text test email to verify SMTP configuration.
     */
    public void sendTestEmail(AppState appState) throws Exception {
        if (appState.smtpHost.get().isBlank()) throw new Exception("SMTP host is not configured.");
        if (appState.emailTo.get().isBlank()) throw new Exception("Recipient address (To) is not configured.");

        Session session = buildSmtpSession(appState);
        String fromAddress = resolveFromAddress(appState);
        Message message = new MimeMessage(session);
        message.setFrom(new InternetAddress(fromAddress));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(appState.emailTo.get()));
        message.setSubject("Log Analyzer Pro — SMTP Test " + LocalDate.now());
        message.setText("SMTP connection is working correctly.\n\nThis test was sent from Log Analyzer Pro.");
        Transport.send(message);
    }

    /**
     * Legacy overload kept for backward compatibility.
     */
    public void sendEmailReport(AnalysisResult result, File csvAttachment,
                                String smtpHost, int smtpPort, String smtpUser,
                                String smtpPassword, String toAddress) throws Exception {
        Properties props = buildSmtpProps(smtpHost, smtpPort, false);
        Session session = Session.getInstance(props, new Authenticator() {
            @Override protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(smtpUser, smtpPassword);
            }
        });

        Message message = new MimeMessage(session);
        message.setFrom(new InternetAddress(smtpUser));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(toAddress));
        message.setSubject("Log Analysis Report - " + LocalDate.now());

        MimeMultipart multipart = new MimeMultipart();
        MimeBodyPart bodyPart = new MimeBodyPart();
        bodyPart.setText("Log Analyzer Report\n\nTotal Transactions: " + result.transactions.size() +
                "\nAverage Duration: " + DF.format(result.avgSeconds) + "s" +
                "\nMax Duration: " + DF.format(result.maxSeconds) + "s" +
                "\nP90: " + DF.format(result.p90) + "s" +
                "\nP99: " + DF.format(result.p99) + "s" +
                "\nAnomalies: " + result.anomalies.size() + "\n\nSee attached CSV.");
        multipart.addBodyPart(bodyPart);
        if (csvAttachment != null && csvAttachment.exists()) {
            MimeBodyPart attachPart = new MimeBodyPart();
            attachPart.attachFile(csvAttachment);
            multipart.addBodyPart(attachPart);
        }
        message.setContent(multipart);
        Transport.send(message);
    }

    // ── Email helpers ────────────────────────────────────────────────────────────

    private Session buildSmtpSession(AppState appState) {
        String host     = appState.smtpHost.get();
        int    port     = appState.smtpPort.get();
        String user     = appState.smtpUser.get();
        String password = appState.smtpPassword.get();
        boolean ssl     = appState.emailSslEnabled.get();
        boolean anonymous = user == null || user.isBlank();

        Properties props = buildSmtpProps(host, port, ssl, anonymous);
        if (anonymous) {
            // No credentials — anonymous relay (e.g. internal SMTP on port 25)
            return Session.getInstance(props);
        } else {
            return Session.getInstance(props, new Authenticator() {
                @Override protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(user, password);
                }
            });
        }
    }

    /**
     * Resolves the FROM address.
     * Priority: explicit smtpFrom field → smtpUser (if it looks like an email) → error.
     */
    private String resolveFromAddress(AppState appState) throws Exception {
        String from = appState.smtpFrom.get();
        if (from != null && !from.isBlank()) return from.trim();
        String user = appState.smtpUser.get();
        if (user != null && !user.isBlank() && user.contains("@")) return user.trim();
        throw new Exception("No FROM address configured. "
                + "Enter a From address in Settings → Email / SMTP Settings.");
    }

    private Properties buildSmtpProps(String host, int port, boolean ssl, boolean anonymous) {
        Properties props = new Properties();
        props.put("mail.smtp.host", host);
        props.put("mail.smtp.port", String.valueOf(SecurityUtil.validateSmtpPort(port)));
        if (anonymous) {
            // Plain unauthenticated relay — no auth, no TLS requirement
            props.put("mail.smtp.auth", "false");
        } else {
            props.put("mail.smtp.auth", "true");
            if (ssl) {
                props.put("mail.smtp.ssl.enable", "true");
            } else {
                // STARTTLS optional (not required) — lets port-587 servers use it
                // but doesn't break plain port-25 relays that don't support it
                props.put("mail.smtp.starttls.enable", "true");
                props.put("mail.smtp.starttls.required", "false");
            }
        }
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");
        return props;
    }

    private Properties buildSmtpProps(String host, int port, boolean ssl) {
        return buildSmtpProps(host, port, ssl, false);
    }

    private String buildHtmlBody(AnalysisResult result) {
        int total     = result.transactions.size();
        String now    = java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        String file   = result.sourceFile != null ? result.sourceFile.getName()              : "N/A";
        String path   = result.sourceFile != null ? result.sourceFile.getAbsolutePath()      : "N/A";
        String server = result.serverName  != null ? result.serverName                       : "N/A";

        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style='font-family:Arial,sans-serif;color:#1E293B;max-width:720px;margin:auto;'>");

        // ── Header ──────────────────────────────────────────────────────────────
        sb.append("<div style='background:#1E293B;color:white;padding:20px;border-radius:6px 6px 0 0;'>")
          .append("<h2 style='margin:0 0 4px 0;font-size:20px;'>Log Analyzer Pro — Analysis Report</h2>")
          .append("<p style='margin:0;color:#94A3B8;font-size:12px;'>Generated: ").append(now).append("</p>")
          .append("</div>");

        sb.append("<div style='background:#F8FAFC;padding:20px;border:1px solid #E2E8F0;border-top:none;'>");

        // ── Source info ──────────────────────────────────────────────────────────
        sb.append("<h3 style='color:#1E293B;margin:0 0 10px 0;font-size:14px;border-bottom:2px solid #E2E8F0;padding-bottom:6px;'>")
          .append("Source Information</h3>");
        sb.append("<table width='100%' cellspacing='0' cellpadding='8' ")
          .append("style='border-collapse:collapse;margin-bottom:20px;font-size:13px;background:white;border:1px solid #E2E8F0;border-radius:4px;'>");
        String[][] sourceRows = {
            {"File",        file},
            {"Full Path",   path},
            {"Server Name", server},
        };
        for (int i = 0; i < sourceRows.length; i++) {
            String bg = i % 2 == 0 ? "#F8FAFC" : "#FFFFFF";
            sb.append("<tr style='background:").append(bg).append(";border-bottom:1px solid #E2E8F0;'>")
              .append("<td style='font-weight:bold;width:140px;color:#475569;'>").append(sourceRows[i][0]).append("</td>")
              .append("<td style='font-family:monospace;word-break:break-all;'>").append(sourceRows[i][1]).append("</td></tr>");
        }
        sb.append("</table>");

        // ── Top stat cards ───────────────────────────────────────────────────────
        sb.append("<table width='100%' cellspacing='8' cellpadding='0' style='margin-bottom:20px;'><tr>");
        appendStatCell(sb, "Total Tx",    String.valueOf(total),             "#2563EB");
        appendStatCell(sb, "Errors",      String.valueOf(result.errorLineCount), "#DC2626");
        appendStatCell(sb, "P90",         DF.format(result.p90) + "s",      "#D97706");
        appendStatCell(sb, "P99",         DF.format(result.p99) + "s",      "#7C3AED");
        sb.append("</tr></table>");

        // ── Performance summary ───────────────────────────────────────────────────
        sb.append("<h3 style='color:#1E293B;margin:0 0 10px 0;font-size:14px;border-bottom:2px solid #E2E8F0;padding-bottom:6px;'>")
          .append("Performance Summary</h3>");
        sb.append("<table width='100%' cellspacing='0' cellpadding='8' ")
          .append("style='border-collapse:collapse;margin-bottom:20px;font-size:13px;'>");
        sb.append("<tr style='background:#1E293B;color:white;'>")
          .append("<th align='left'>Metric</th><th align='right'>Value</th></tr>");
        String[][] perfRows = {
            {"Average Duration",  DF.format(result.avgSeconds) + "s"},
            {"Min Duration",      DF.format(result.minSeconds) + "s"},
            {"Max Duration",      DF.format(result.maxSeconds) + "s"},
            {"Std Deviation",     DF.format(result.stdDevSeconds) + "s"},
            {"P50 (median)",      DF.format(result.p50) + "s"},
            {"P90",               DF.format(result.p90) + "s"},
            {"P95",               DF.format(result.p95) + "s"},
            {"P99",               DF.format(result.p99) + "s"},
            {"Unmatched Entries", String.valueOf(result.unmatchedCount)},
            {"Anomalies (>3σ)",   String.valueOf(result.anomalies.size())},
            {"Duplicate IDs",     String.valueOf(result.duplicateIds.size())},
        };
        for (int i = 0; i < perfRows.length; i++) {
            String bg = i % 2 == 0 ? "#F8FAFC" : "#FFFFFF";
            sb.append("<tr style='background:").append(bg).append(";border-bottom:1px solid #E2E8F0;'>")
              .append("<td>").append(perfRows[i][0]).append("</td>")
              .append("<td align='right'><strong>").append(perfRows[i][1]).append("</strong></td></tr>");
        }
        sb.append("</table>");

        // ── Error / Warn counts ───────────────────────────────────────────────────
        sb.append("<h3 style='color:#1E293B;margin:0 0 10px 0;font-size:14px;border-bottom:2px solid #E2E8F0;padding-bottom:6px;'>")
          .append("Log Level Counts</h3>");
        sb.append("<table width='100%' cellspacing='0' cellpadding='8' ")
          .append("style='border-collapse:collapse;margin-bottom:20px;font-size:13px;'>");
        sb.append("<tr style='background:#1E293B;color:white;'>")
          .append("<th align='left'>Level</th><th align='right'>Line Count</th></tr>");
        int infoCount = Math.max(0, total * 2 - result.errorLineCount - result.warnLineCount);
        String[][] levelRows = {
            {"ERROR", String.valueOf(result.errorLineCount)},
            {"WARN",  String.valueOf(result.warnLineCount)},
            {"INFO",  String.valueOf(infoCount)},
        };
        String[] levelColors = {"#DC2626", "#D97706", "#16A34A"};
        for (int i = 0; i < levelRows.length; i++) {
            String bg = i % 2 == 0 ? "#F8FAFC" : "#FFFFFF";
            sb.append("<tr style='background:").append(bg).append(";border-bottom:1px solid #E2E8F0;'>")
              .append("<td><span style='background:").append(levelColors[i])
              .append(";color:white;padding:1px 8px;border-radius:10px;font-size:11px;font-weight:bold;'>")
              .append(levelRows[i][0]).append("</span></td>")
              .append("<td align='right'><strong>").append(levelRows[i][1]).append("</strong></td></tr>");
        }
        sb.append("</table>");

        // ── Threshold breaches ────────────────────────────────────────────────────
        if (!result.thresholdCounts.isEmpty()) {
            sb.append("<h3 style='color:#1E293B;margin:0 0 10px 0;font-size:14px;border-bottom:2px solid #E2E8F0;padding-bottom:6px;'>")
              .append("Threshold Breaches</h3>");
            sb.append("<table width='100%' cellspacing='0' cellpadding='8' style='border-collapse:collapse;margin-bottom:20px;font-size:13px;'>");
            sb.append("<tr style='background:#1E293B;color:white;'><th align='left'>Threshold</th>")
              .append("<th align='right'>Count</th><th align='right'>% of Total</th></tr>");
            int r = 0;
            for (var entry : result.thresholdCounts.entrySet()) {
                double pct = total > 0 ? (entry.getValue() * 100.0 / total) : 0;
                String bg = r++ % 2 == 0 ? "#F8FAFC" : "#FFFFFF";
                String color = pct > 20 ? "#DC2626" : pct >= 5 ? "#D97706" : "#16A34A";
                sb.append("<tr style='background:").append(bg).append(";border-bottom:1px solid #E2E8F0;'>")
                  .append("<td>&gt; ").append(entry.getKey()).append("</td>")
                  .append("<td align='right'>").append(entry.getValue()).append("</td>")
                  .append("<td align='right' style='color:").append(color).append(";font-weight:bold;'>")
                  .append(DF_PCT.format(pct)).append("%</td></tr>");
            }
            sb.append("</table>");
        }

        // ── Detailed breakdown — hourly ────────────────────────────────────────────
        if (!result.hourlyTransactionCounts.isEmpty()) {
            sb.append("<h3 style='color:#1E293B;margin:0 0 10px 0;font-size:14px;border-bottom:2px solid #E2E8F0;padding-bottom:6px;'>")
              .append("Detailed Breakdown — Hourly Activity</h3>");
            sb.append("<table width='100%' cellspacing='0' cellpadding='8' style='border-collapse:collapse;margin-bottom:20px;font-size:13px;'>");
            sb.append("<tr style='background:#1E293B;color:white;'>")
              .append("<th align='left'>Hour</th>")
              .append("<th align='right'>Transactions</th>")
              .append("<th align='right'>Errors</th>")
              .append("<th align='right'>Error Rate</th></tr>");
            int r = 0;
            for (int h = 0; h < 24; h++) {
                long txCount  = result.hourlyTransactionCounts.getOrDefault(h, 0L);
                long errCount = result.hourlyErrorCounts.getOrDefault(h, 0L);
                if (txCount == 0 && errCount == 0) continue;
                double errRate = txCount > 0 ? (errCount * 100.0 / txCount) : 0.0;
                String bg    = r++ % 2 == 0 ? "#F8FAFC" : "#FFFFFF";
                String eCol  = errCount > 0 ? "#DC2626" : "#16A34A";
                sb.append("<tr style='background:").append(bg).append(";border-bottom:1px solid #E2E8F0;'>")
                  .append("<td><strong>").append(String.format("%02d:00–%02d:59", h, h)).append("</strong></td>")
                  .append("<td align='right'>").append(txCount).append("</td>")
                  .append("<td align='right' style='color:").append(eCol).append(";font-weight:bold;'>")
                  .append(errCount).append("</td>")
                  .append("<td align='right'>").append(DF_PCT.format(errRate)).append("%</td></tr>");
            }
            sb.append("</table>");
        }

        // ── Top 10 slowest ────────────────────────────────────────────────────────
        if (!result.transactions.isEmpty()) {
            sb.append("<h3 style='color:#1E293B;margin:0 0 10px 0;font-size:14px;border-bottom:2px solid #E2E8F0;padding-bottom:6px;'>")
              .append("Top 10 Slowest Transactions</h3>");
            sb.append("<table width='100%' cellspacing='0' cellpadding='8' style='border-collapse:collapse;margin-bottom:20px;font-size:12px;'>");
            sb.append("<tr style='background:#1E293B;color:white;'>")
              .append("<th align='left'>#</th><th align='left'>Transaction ID</th>")
              .append("<th align='right'>Duration</th><th align='right'>Start</th><th align='right'>End</th></tr>");
            List<TransactionResult> sorted = new ArrayList<>(result.transactions);
            sorted.sort((a, b) -> Double.compare(b.getDurationSeconds(), a.getDurationSeconds()));
            int rank = 1;
            for (TransactionResult t : sorted.subList(0, Math.min(10, sorted.size()))) {
                String bg = rank % 2 == 0 ? "#F8FAFC" : "#FFFFFF";
                String dColor = t.getDurationSeconds() > 60 ? "#DC2626"
                              : t.getDurationSeconds() > 30 ? "#D97706" : "#1E293B";
                sb.append("<tr style='background:").append(bg).append(";border-bottom:1px solid #E2E8F0;'>")
                  .append("<td>").append(rank++).append("</td>")
                  .append("<td style='font-family:monospace;'>").append(t.getId()).append("</td>")
                  .append("<td align='right' style='font-weight:bold;color:").append(dColor).append(";'>")
                  .append(DF.format(t.getDurationSeconds())).append("s</td>")
                  .append("<td align='right'>").append(t.getStartTime()).append("</td>")
                  .append("<td align='right'>").append(t.getEndTime()).append("</td></tr>");
            }
            sb.append("</table>");
        }

        // ── Footer ────────────────────────────────────────────────────────────────
        sb.append("<p style='color:#94A3B8;font-size:11px;margin-top:16px;border-top:1px solid #E2E8F0;padding-top:12px;'>")
          .append("Full transaction details are in the attached CSV file. Sent by Log Analyzer Pro.")
          .append("</p>");
        sb.append("</div></body></html>");
        return sb.toString();
    }

    private void appendStatCell(StringBuilder sb, String label, String value, String color) {
        sb.append("<td style='background:white;border:1px solid #E2E8F0;border-radius:4px;padding:12px;text-align:center;'>")
          .append("<div style='font-size:11px;color:#64748B;'>").append(label).append("</div>")
          .append("<div style='font-size:20px;font-weight:bold;color:").append(color).append(";'>")
          .append(value).append("</div></td>");
    }

    // Functional interface for PDF helper lambdas
    @FunctionalInterface
    private interface DrawLine {
        void draw(String text, float x) throws IOException;
    }
}
