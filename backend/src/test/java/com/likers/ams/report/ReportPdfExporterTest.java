package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceTone;
import com.lowagie.text.pdf.PdfPRow;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReportPdfExporterTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 2);
    private static final LocalDateTime SIGN_IN = LocalDateTime.of(2026, 12, 2, 3, 30);

    private final ReportPdfExporter exporter = new ReportPdfExporter();

    @Test
    void payrollTableHasTwelveColumnsForTheHeaderAndEveryRow() {
        PdfPTable table = exporter.payrollTable(payrollReport(List.of(
                row(PayrollDayStatus.PRESENT, SIGN_IN, 8 * 3600, 1800, 0),
                row(PayrollDayStatus.ABSENT, null, 0, 0, 8 * 3600)
        )), java.time.ZoneId.of("Asia/Kolkata"));

        assertThat(table.getNumberOfColumns()).isEqualTo(12);
        assertThat(table.getRows()).allSatisfy(row ->
                assertThat(row.getCells()).hasSize(12));
        assertThat(table.getRows().get(0).getCells())
                .allSatisfy(cell -> assertThat(cell).isNotNull());
    }

    @Test
    void totalsTableHasNineColumnsForTheHeaderAndEveryRow() {
        PdfPTable table = exporter.totalsTable(payrollReport(List.of()));

        assertThat(table.getNumberOfColumns()).isEqualTo(9);
        assertThat(table.getRows()).allSatisfy(row ->
                assertThat(row.getCells()).hasSize(9));
    }

    @Test
    void pdfTextIsPlainTextAndNotExcelSanitized() {
        PdfPTable table = exporter.payrollTable(payrollReport(List.of(
                row("=1+1", PayrollDayStatus.PRESENT, SIGN_IN, 8 * 3600, 0)
        )), java.time.ZoneId.of("Asia/Kolkata"));

        // First row is the header; the data row follows it.
        assertThat(table.getRows().get(1).getCells()[0].getPhrase().getContent())
                .isEqualTo("=1+1");
    }

    @Test
    void metAndBelowOnlyAppearForAPresentDayWithASignIn() {
        PdfPTable table = exporter.payrollTable(payrollReport(List.of(
                row(PayrollDayStatus.PRESENT, SIGN_IN, 8 * 3600, 1800, 0),
                row(PayrollDayStatus.PRESENT, SIGN_IN, 7 * 3600, 1800, 3600),
                row(PayrollDayStatus.ABSENT, null, 0, 0, 8 * 3600)
        )), java.time.ZoneId.of("Asia/Kolkata"));

        List<PdfPRow> rows = table.getRows();
        assertThat(rows.get(1).getCells()[7].getPhrase().getContent()).contains("(met)");
        assertThat(rows.get(2).getCells()[7].getPhrase().getContent()).contains("(below)");
        assertThat(rows.get(3).getCells()[7].getPhrase().getContent())
                .doesNotContain("(met)")
                .doesNotContain("(below)");
    }

    @Test
    void lateOverBreakAndShortfallAreRed() {
        PdfPTable table = exporter.payrollTable(payrollReport(List.of(
                row("Ada Lovelace", PayrollDayStatus.PRESENT, SIGN_IN, 7 * 3600, 4500, 3600)
        )), java.time.ZoneId.of("Asia/Kolkata"));

        java.awt.Color red = new java.awt.Color(254, 226, 226);
        PdfPRow data = table.getRows().get(1);
        assertThat(data.getCells()[5].getBackgroundColor()).isEqualTo(red);
        assertThat(data.getCells()[8].getBackgroundColor()).isEqualTo(red);
        assertThat(data.getCells()[8].getPhrase().getContent()).contains("(over)");
        assertThat(data.getCells()[10].getBackgroundColor()).isEqualTo(red);
    }

    @Test
    void performancePdfStatesThePunctualityFormulaAndNoCompositeScore() throws IOException {
        byte[] pdf = exporter.performancePdf(performanceReport());
        PdfReader reader = new PdfReader(pdf);
        try {
            String text = new PdfTextExtractor(reader).getTextFromPage(1)
                    .replaceAll("\\s+", " ");
            assertThat(text).contains("Punctuality % =");
            assertThat(text).contains("no composite score");
        } finally {
            reader.close();
        }
    }

    private PayrollReport payrollReport(List<PayrollReport.Row> rows) {
        return new PayrollReport(
                DATE,
                DATE,
                LocalDateTime.of(2026, 12, 2, 10, 0),
                "Asia/Kolkata",
                "admin",
                rows,
                List.of(totals())
        );
    }

    private PayrollReport.Row row(
            PayrollDayStatus status,
            LocalDateTime signIn,
            long netSeconds,
            long breakSeconds,
            long shortfallSeconds
    ) {
        return row("Ada Lovelace", status, signIn, netSeconds, breakSeconds, shortfallSeconds);
    }

    private PayrollReport.Row row(
            String name,
            PayrollDayStatus status,
            LocalDateTime signIn,
            long netSeconds,
            long shortfallSeconds
    ) {
        return row(name, status, signIn, netSeconds, 1800, shortfallSeconds);
    }

    private PayrollReport.Row row(
            String name,
            PayrollDayStatus status,
            LocalDateTime signIn,
            long netSeconds,
            long breakSeconds,
            long shortfallSeconds
    ) {
        return new PayrollReport.Row(
                42L,
                "EMP-42",
                name,
                DATE,
                status,
                signIn,
                signIn == null ? null : signIn.plusHours(8),
                30 * 60,
                9 * 3600,
                netSeconds,
                breakSeconds,
                0,
                shortfallSeconds,
                shortfallSeconds > 0 ? AttendanceTone.RED : AttendanceTone.GREEN,
                breakSeconds > 3600 ? AttendanceTone.RED : AttendanceTone.YELLOW,
                shortfallSeconds > 0 ? "SHORTFALL" : ""
        );
    }

    private PayrollReport.EmployeeTotals totals() {
        return new PayrollReport.EmployeeTotals(
                42L, "EMP-42", "Ada Lovelace", 1, 0, 0, 0,
                8 * 3600, 30 * 60, 0, 0
        );
    }

    private PerformanceReport performanceReport() {
        return new PerformanceReport(
                42L,
                "Ada Lovelace",
                DATE,
                DATE,
                LocalDateTime.of(2026, 12, 2, 10, 0),
                "Asia/Kolkata",
                1, 0, 0, 0, 100.0,
                8 * 3600, 8 * 3600, 1800, 0, 0,
                2, 1, 1, 0, 0, 0, 3600,
                0, 1800,
                List.of()
        );
    }
}
