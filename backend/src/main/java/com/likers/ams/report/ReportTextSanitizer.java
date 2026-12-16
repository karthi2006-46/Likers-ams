package com.likers.ams.report;

/**
 * Prevents spreadsheet formula injection: text starting with =, +, - or @ is
 * prefixed with an apostrophe so Excel/LibreOffice treat it as text.
 */
public final class ReportTextSanitizer {
    private ReportTextSanitizer() {
    }

    public static String cellText(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) {
            return "'" + value;
        }
        return value;
    }

    public static String duration(long seconds) {
        long safe = Math.max(0, seconds);
        long hours = safe / 3600;
        long minutes = (safe % 3600) / 60;
        return hours + "h " + String.format("%02d", minutes) + "m";
    }
}
