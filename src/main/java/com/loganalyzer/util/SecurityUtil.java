package com.loganalyzer.util;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Lightweight security helpers.
 * Passwords are obfuscated (not encrypted) in the registry — suitable for
 * preventing casual shoulder-surfing; not a substitute for a proper secrets
 * manager in a production environment.
 */
public class SecurityUtil {

    // ── Password obfuscation ──────────────────────────────────────────────────
    // XOR against a static key, then Base64. Keeps plain text out of the
    // registry while keeping the dependency footprint at zero.

    private static final byte[] KEY = "LogAnalyzerPro#2026$SXI".getBytes(StandardCharsets.UTF_8);

    public static String obfuscate(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        byte[] bytes = plain.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            out[i] = (byte) (bytes[i] ^ KEY[i % KEY.length]);
        }
        return Base64.getEncoder().encodeToString(out);
    }

    public static String deobfuscate(String encoded) {
        if (encoded == null || encoded.isEmpty()) return "";
        try {
            byte[] bytes = Base64.getDecoder().decode(encoded);
            byte[] out = new byte[bytes.length];
            for (int i = 0; i < bytes.length; i++) {
                out[i] = (byte) (bytes[i] ^ KEY[i % KEY.length]);
            }
            return new String(out, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return ""; // corrupted or plain-text legacy value
        }
    }

    // ── Email header injection prevention ────────────────────────────────────
    // Strip CR, LF and null chars that could inject extra SMTP headers.

    private static final Pattern HEADER_INJECTION = Pattern.compile("[\r\n\0]");

    public static String sanitizeEmailAddress(String addr) {
        if (addr == null) return "";
        return HEADER_INJECTION.matcher(addr.trim()).replaceAll("");
    }

    /** Sanitise every comma-separated address in a To/CC field. */
    public static String sanitizeEmailList(String addrList) {
        if (addrList == null || addrList.isBlank()) return "";
        String[] parts = addrList.split(",");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            String clean = sanitizeEmailAddress(part);
            if (!clean.isEmpty()) {
                if (!sb.isEmpty()) sb.append(",");
                sb.append(clean);
            }
        }
        return sb.toString();
    }

    // ── SMTP port validation ──────────────────────────────────────────────────

    public static int validateSmtpPort(int port) {
        if (port < 1 || port > 65535) return 587; // sane default
        return port;
    }

    // ── Log file path validation ──────────────────────────────────────────────

    public static boolean isSafeLogPath(String path) {
        if (path == null || path.isBlank()) return false;
        // Block null bytes and obvious path traversal
        return !path.contains("\0") && !path.contains("../") && !path.contains("..\\");
    }
}
