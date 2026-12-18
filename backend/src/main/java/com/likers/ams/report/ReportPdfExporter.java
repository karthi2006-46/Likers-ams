package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceTone;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * PDF exports for the payroll and performance reports (Policy 6.1, 6.2).
 * Uses OpenPDF's built-in Helvetica fonts, which cover Latin text only.
 */
@Component
public class ReportPdfExporter {
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14);
    private static final Font SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11);
    private static final Font META = FontFactory.getFont(FontFactory.HELVETICA, 8);
    private static final Font HEADER = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7, Color.WHITE);
    private static final Font CELL = FontFactory.getFont(FontFactory.HELVETICA, 7);
    private static final Color RED = new Color(254, 226, 226);
    private static final Color GREEN = new Color(220, 252, 231);
    private static final Color YELLOW = new Color(254, 249, 195);
    private static final Color HEADER_BACKGROUND = new Color(71, 85, 105);

    private static final String[] PAYROLL_HEADERS = {
            "Employee", "Date", "Status", "Sign-in", "Sign-out", "Late",
            "Login", "Net", "Break", "OT", "Short", "Flags"
    };
    private static final String[] TOTALS_HEADERS = {
            "Employee", "Present", "Absent", "Leave", "Late days",
            "Net work", "Break", "Overtime", "Shortfall"
    };

    public byte[] payrollPdf(PayrollReport report) {
        Document document = new Document(PageSize.A4.rotate(), 20, 20, 20, 20);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(document, out);
            document.open();
            ZoneId zone = ZoneId.of(report.timezoneId());
            document.add(new Paragraph("Payroll attendance report", TITLE));
            document.add(meta("Period " + report.from() + " to " + report.to()
                    + " | Generated " + localTime(report.generatedAtUtc(), zone)
                    + " (" + report.timezoneId() + ") | By " + report.generatedBy()));
            document.add(meta("Attendance only - no salary amounts, overtime rates or deductions. "
                    + "Future days are not included."));
            document.add(payrollTable(report, zone));

            document.newPage();
            document.add(new Paragraph("Totals per employee", SECTION));
            document.add(totalsTable(report));
            document.close();
            return out.toByteArray();
        } catch (DocumentException exception) {
            throw new IllegalStateException("The PDF report could not be generated.", exception);
        }
    }

    public byte[] performancePdf(PerformanceReport report) {
        Document document = new Document(PageSize.A4, 36, 36, 36, 36);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            PdfWriter.getInstance(document, out);
            document.open();
            ZoneId zone = ZoneId.of(report.timezoneId());
            document.add(new Paragraph("Performance report - " + report.employeeName(), TITLE));
            document.add(meta("Period " + report.from() + " to " + report.to()
                    + " | Generated " + localTime(report.generatedAtUtc(), zone)
                    + " (" + report.timezoneId() + ")"));

            document.add(section("Attendance"));
            document.add(metricsTable(new String[][]{
                    {"Present days", String.valueOf(report.presentDays())},
                    {"Absent days", String.valueOf(report.absentDays())},
                    {"Leave days", String.valueOf(report.leaveDays())},
                    {"Late days", String.valueOf(report.lateDays())},
                    {"Punctuality", report.punctualityPercentage() + " %"}
            }));

            document.add(section("Hours"));
            document.add(metricsTable(new String[][]{
                    {"Net work", ReportTextSanitizer.duration(report.netWorkSeconds())},
                    {"Shift hours", ReportTextSanitizer.duration(report.shiftSeconds())},
                    {"Break time", ReportTextSanitizer.duration(report.breakSeconds())},
                    {"Overtime", ReportTextSanitizer.duration(report.overtimeSeconds())},
                    {"Shortfall below required", ReportTextSanitizer.duration(report.shortfallSeconds())}
            }));

            document.add(section("Tasks"));
            document.add(metricsTable(new String[][]{
                    {"Assigned", String.valueOf(report.tasksAssigned())},
                    {"Completed", String.valueOf(report.tasksCompleted())},
                    {"Completed on time", String.valueOf(report.tasksCompletedOnTime())},
                    {"Extensions requested", String.valueOf(report.extensionsRequested())},
                    {"Extensions approved", String.valueOf(report.extensionsApproved())},
                    {"Extensions rejected", String.valueOf(report.extensionsRejected())},
                    {"Time logged", ReportTextSanitizer.duration(report.taskTimeLoggedSeconds())}
            }));

            document.add(section("Break discipline"));
            document.add(metricsTable(new String[][]{
                    {"Days over the break allowance", String.valueOf(report.daysOverBreakLimit())},
                    {"Average break per attended day", ReportTextSanitizer.duration(report.averageBreakSeconds())}
            }));

            document.add(section("Notes"));
            document.add(meta("Punctuality % = (days with a session and no late sign-in / days with a session) x 100."));
            for (String note : report.notes()) {
                document.add(meta("- " + note));
            }
            document.add(meta("Metrics only - no composite score is calculated."));
            document.close();
            return out.toByteArray();
        } catch (DocumentException exception) {
            throw new IllegalStateException("The PDF report could not be generated.", exception);
        }
    }

    // Package-private so tests can assert header/cell column counts without parsing the PDF.
    PdfPTable payrollTable(PayrollReport report, ZoneId zone) {
        PdfPTable table = new PdfPTable(PAYROLL_HEADERS.length);
        table.setWidths(new float[]{
                2.3f, 1f, 1.1f, 1.2f, 1.2f, 0.7f, 1f, 1.3f, 1.3f, 1f, 1f, 2f
        });
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : PAYROLL_HEADERS) {
            table.addCell(headerCell(header));
        }
        for (PayrollReport.Row row : report.rows()) {
            boolean workingDayWithSignIn = row.status() == PayrollDayStatus.PRESENT
                    && row.signInAtUtc() != null;

            table.addCell(cell(row.employeeName()));
            table.addCell(cell(String.valueOf(row.date())));
            table.addCell(cell(row.status().name()));
            table.addCell(cell(row.signInAtUtc() == null ? "" : localTime(row.signInAtUtc(), zone)));
            table.addCell(cell(row.signOutAtUtc() == null ? "" : localTime(row.signOutAtUtc(), zone)));

            long lateMinutes = row.lateSeconds() / 60;
            PdfPCell late = cell(lateMinutes == 0 ? "" : lateMinutes + "m late");
            if (lateMinutes > 0) {
                late.setBackgroundColor(RED);
            }
            table.addCell(late);

            table.addCell(cell(ReportTextSanitizer.duration(row.loginSeconds())));

            String netSuffix = workingDayWithSignIn
                    ? (row.shortfallSeconds() > 0 ? " (below)" : " (met)")
                    : "";
            PdfPCell net = cell(ReportTextSanitizer.duration(row.netWorkSeconds()) + netSuffix);
            if (workingDayWithSignIn) {
                net.setBackgroundColor(row.netWorkTone() == AttendanceTone.GREEN ? GREEN : RED);
            }
            table.addCell(net);

            PdfPCell breakCell = cell(ReportTextSanitizer.duration(row.breakSeconds())
                    + (row.breakTone() == AttendanceTone.RED ? " (over)" : ""));
            if (row.breakSeconds() > 0) {
                breakCell.setBackgroundColor(row.breakTone() == AttendanceTone.RED ? RED : YELLOW);
            }
            table.addCell(breakCell);

            table.addCell(cell(ReportTextSanitizer.duration(row.overtimeSeconds())));

            PdfPCell shortfall = cell(ReportTextSanitizer.duration(row.shortfallSeconds()));
            if (row.shortfallSeconds() > 0) {
                shortfall.setBackgroundColor(RED);
            }
            table.addCell(shortfall);
            table.addCell(cell(row.flags()));
        }
        return table;
    }

    PdfPTable totalsTable(PayrollReport report) {
        PdfPTable table = new PdfPTable(TOTALS_HEADERS.length);
        table.setWidths(new float[]{3f, 1f, 1f, 1f, 1f, 1.4f, 1.4f, 1.4f, 1.4f});
        table.setWidthPercentage(100);
        for (String header : TOTALS_HEADERS) {
            table.addCell(headerCell(header));
        }
        for (PayrollReport.EmployeeTotals totals : report.totals()) {
            table.addCell(cell(totals.employeeName()));
            table.addCell(cell(String.valueOf(totals.presentDays())));
            table.addCell(cell(String.valueOf(totals.absentDays())));
            table.addCell(cell(String.valueOf(totals.leaveDays())));
            table.addCell(cell(String.valueOf(totals.lateDays())));
            table.addCell(cell(ReportTextSanitizer.duration(totals.netWorkSeconds())));
            table.addCell(cell(ReportTextSanitizer.duration(totals.breakSeconds())));
            table.addCell(cell(ReportTextSanitizer.duration(totals.overtimeSeconds())));
            table.addCell(cell(ReportTextSanitizer.duration(totals.shortfallSeconds())));
        }
        return table;
    }

    private PdfPTable metricsTable(String[][] values) {
        PdfPTable table = new PdfPTable(2);
        table.setWidths(new float[]{2f, 3f});
        table.setWidthPercentage(80);
        table.setHorizontalAlignment(Element.ALIGN_LEFT);
        for (String[] value : values) {
            table.addCell(cell(value[0]));
            table.addCell(cell(value[1]));
        }
        return table;
    }

    private Paragraph section(String text) {
        Paragraph paragraph = new Paragraph(text, SECTION);
        paragraph.setSpacingBefore(12);
        paragraph.setSpacingAfter(4);
        return paragraph;
    }

    private Paragraph meta(String text) {
        return new Paragraph(text, META);
    }

    private PdfPCell headerCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, HEADER));
        cell.setBackgroundColor(HEADER_BACKGROUND);
        cell.setPadding(3);
        return cell;
    }

    /** PDF text is not a spreadsheet cell: no formula sanitizer is applied here. */
    private PdfPCell cell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text == null ? "" : text, CELL));
        cell.setPadding(2);
        return cell;
    }

    private String localTime(LocalDateTime utc, ZoneId zone) {
        return DATE_TIME_FORMAT.format(utc.atZone(ZoneOffset.UTC).withZoneSameInstant(zone));
    }
}
