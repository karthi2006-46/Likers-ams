package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceTone;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PayrollReportExcelExporterTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 2);
    private static final LocalDateTime SIGN_IN = LocalDateTime.of(2026, 12, 2, 3, 30);

    private final PayrollReportExcelExporter exporter = new PayrollReportExcelExporter();

    @Test
    void textCellsAreProtectedAgainstFormulaInjection() throws IOException {
        PayrollReport report = report(
                List.of(row(
                        "=cmd|' /C calc'!A0",
                        "+SUM(A1)",
                        PayrollDayStatus.PRESENT,
                        SIGN_IN,
                        8 * 3600,
                        1800,
                        0,
                        0,
                        AttendanceTone.GREEN,
                        AttendanceTone.YELLOW,
                        "@evil"
                )),
                List.of(totals("=1+1")),
                "-2+3"
        );

        try (XSSFWorkbook workbook = read(exporter.toExcel(report))) {
            Cell generatedBy = workbook.getSheet("Info").getRow(3).getCell(1);
            assertThat(generatedBy.getStringCellValue()).isEqualTo("'-2+3");

            Cell name = workbook.getSheet("Daily").getRow(1).getCell(0);
            Cell code = workbook.getSheet("Daily").getRow(1).getCell(1);
            Cell flags = workbook.getSheet("Daily").getRow(1).getCell(17);
            assertThat(name.getStringCellValue()).isEqualTo("'=cmd|' /C calc'!A0");
            assertThat(code.getStringCellValue()).isEqualTo("'+SUM(A1)");
            assertThat(flags.getStringCellValue()).isEqualTo("'@evil");

            Cell totalsName = workbook.getSheet("Totals").getRow(1).getCell(0);
            assertThat(totalsName.getStringCellValue()).isEqualTo("'=1+1");
        }
    }

    @Test
    void minuteColumnsAreNumericAndDurationsStayReadableText() throws IOException {
        PayrollReport report = report(
                List.of(row(
                        PayrollDayStatus.PRESENT,
                        SIGN_IN,
                        8 * 3600,
                        65 * 60,
                        20 * 60,
                        AttendanceTone.GREEN,
                        AttendanceTone.RED
                )),
                List.of(totals("Ada Lovelace")),
                "admin"
        );

        try (XSSFWorkbook workbook = read(exporter.toExcel(report))) {
            Sheet daily = workbook.getSheet("Daily");
            Cell date = daily.getRow(1).getCell(2);
            assertThat(date.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(DateUtil.isCellDateFormatted(date)).isTrue();

            Cell signIn = daily.getRow(1).getCell(4);
            assertThat(signIn.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(DateUtil.isCellDateFormatted(signIn)).isTrue();

            assertThat(daily.getRow(1).getCell(7).getNumericCellValue()).isEqualTo(540);
            assertThat(daily.getRow(1).getCell(8).getStringCellValue()).isEqualTo("9h 00m");
            assertThat(daily.getRow(1).getCell(9).getNumericCellValue()).isEqualTo(480);
            assertThat(daily.getRow(1).getCell(10).getStringCellValue()).startsWith("8h 00m");
            assertThat(daily.getRow(1).getCell(11).getNumericCellValue()).isEqualTo(65);
            assertThat(daily.getRow(1).getCell(12).getStringCellValue()).isEqualTo("1h 05m (over)");
            assertThat(daily.getRow(1).getCell(13).getNumericCellValue()).isZero();
            assertThat(daily.getRow(1).getCell(15).getNumericCellValue()).isEqualTo(20);
            assertThat(daily.getRow(1).getCell(16).getStringCellValue()).isEqualTo("0h 20m");
            assertThat(daily.getRow(1).getCell(6).getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.ROSE.getIndex());
            assertThat(daily.getRow(1).getCell(15).getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.ROSE.getIndex());
            assertThat(daily.getRow(1).getCell(16).getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.ROSE.getIndex());

            Sheet totals = workbook.getSheet("Totals");
            assertThat(totals.getRow(1).getCell(6).getNumericCellValue()).isEqualTo(480);
            assertThat(totals.getRow(1).getCell(7).getStringCellValue()).isEqualTo("8h 00m");
            assertThat(totals.getRow(1).getCell(8).getNumericCellValue()).isEqualTo(65);
        }
    }

    @Test
    void netWorkColorAndSuffixOnlyApplyToAPresentDayWithASignIn() throws IOException {
        PayrollReport report = report(
                List.of(
                        row(PayrollDayStatus.PRESENT, SIGN_IN, 8 * 3600, 1800, 0,
                                AttendanceTone.GREEN, AttendanceTone.YELLOW),
                        row(PayrollDayStatus.PRESENT, SIGN_IN, 7 * 3600, 1800, 3600,
                                AttendanceTone.RED, AttendanceTone.YELLOW),
                        row(PayrollDayStatus.ABSENT, null, 0, 0, 8 * 3600,
                                AttendanceTone.RED, AttendanceTone.YELLOW)
                ),
                List.of(totals("Ada Lovelace")),
                "admin"
        );

        try (XSSFWorkbook workbook = read(exporter.toExcel(report))) {
            Sheet daily = workbook.getSheet("Daily");

            Cell met = daily.getRow(1).getCell(10);
            assertThat(met.getStringCellValue()).endsWith("(met)");
            assertThat(met.getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.LIGHT_GREEN.getIndex());

            Cell below = daily.getRow(2).getCell(10);
            assertThat(below.getStringCellValue()).endsWith("(below)");
            assertThat(below.getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.ROSE.getIndex());

            Cell absent = daily.getRow(3).getCell(10);
            assertThat(absent.getStringCellValue()).doesNotContain("(met)").doesNotContain("(below)");
            assertThat(absent.getCellStyle().getFillPattern()).isEqualTo(FillPatternType.NO_FILL);
        }
    }

    @Test
    void breakIsYellowWithinTheAllowanceAndRedWithOverLabelAboveIt() throws IOException {
        PayrollReport report = report(
                List.of(
                        row(PayrollDayStatus.PRESENT, SIGN_IN, 8 * 3600, 3600, 0,
                                AttendanceTone.GREEN, AttendanceTone.YELLOW),
                        row(PayrollDayStatus.PRESENT, SIGN_IN, 8 * 3600, 4500, 0,
                                AttendanceTone.GREEN, AttendanceTone.RED)
                ),
                List.of(totals("Ada Lovelace")),
                "admin"
        );

        try (XSSFWorkbook workbook = read(exporter.toExcel(report))) {
            Sheet daily = workbook.getSheet("Daily");

            Cell within = daily.getRow(1).getCell(12);
            assertThat(within.getStringCellValue()).isEqualTo("1h 00m");
            assertThat(within.getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.LIGHT_YELLOW.getIndex());

            Cell over = daily.getRow(2).getCell(12);
            assertThat(over.getStringCellValue()).isEqualTo("1h 15m (over)");
            assertThat(over.getCellStyle().getFillForegroundColor())
                    .isEqualTo(IndexedColors.ROSE.getIndex());
        }
    }

    private XSSFWorkbook read(byte[] bytes) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private PayrollReport report(
            List<PayrollReport.Row> rows,
            List<PayrollReport.EmployeeTotals> totals,
            String generatedBy
    ) {
        return new PayrollReport(
                DATE,
                DATE,
                LocalDateTime.of(2026, 12, 2, 10, 0),
                "Asia/Kolkata",
                generatedBy,
                rows,
                totals
        );
    }

    private PayrollReport.Row row(
            PayrollDayStatus status,
            LocalDateTime signIn,
            long netSeconds,
            long breakSeconds,
            long shortfallSeconds,
            AttendanceTone netTone,
            AttendanceTone breakTone
    ) {
        return row("Ada Lovelace", "EMP-42", status, signIn, netSeconds, breakSeconds,
                0, shortfallSeconds, netTone, breakTone, "");
    }

    private PayrollReport.Row row(
            String name,
            String code,
            PayrollDayStatus status,
            LocalDateTime signIn,
            long netSeconds,
            long breakSeconds,
            long overtimeSeconds,
            long shortfallSeconds,
            AttendanceTone netTone,
            AttendanceTone breakTone,
            String flags
    ) {
        return new PayrollReport.Row(
                42L,
                code,
                name,
                DATE,
                status,
                signIn,
                signIn == null ? null : signIn.plusHours(8),
                30 * 60,
                9 * 3600,
                netSeconds,
                breakSeconds,
                overtimeSeconds,
                shortfallSeconds,
                netTone,
                breakTone,
                flags
        );
    }

    private PayrollReport.EmployeeTotals totals(String name) {
        return new PayrollReport.EmployeeTotals(
                42L, "EMP-42", name, 1, 0, 0, 0,
                8 * 3600, 65 * 60, 0, 20 * 60
        );
    }
}
