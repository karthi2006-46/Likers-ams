package com.likers.ams.report;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReportTextSanitizerTest {

    @Test
    void neutralizesEverySpreadsheetFormulaPrefix() {
        assertThat(ReportTextSanitizer.cellText("=1+1")).isEqualTo("'=1+1");
        assertThat(ReportTextSanitizer.cellText("+SUM(A1)")).isEqualTo("'+SUM(A1)");
        assertThat(ReportTextSanitizer.cellText("-2+3")).isEqualTo("'-2+3");
        assertThat(ReportTextSanitizer.cellText("@HYPERLINK")).isEqualTo("'@HYPERLINK");
    }

    @Test
    void neutralizesAFormulaHiddenBehindLeadingSpaces() {
        assertThat(ReportTextSanitizer.cellText("  =1+1")).isEqualTo("'  =1+1");
    }

    @Test
    void leavesPlainTextAndNullUntouched() {
        assertThat(ReportTextSanitizer.cellText("Ada Lovelace")).isEqualTo("Ada Lovelace");
        assertThat(ReportTextSanitizer.cellText(null)).isEmpty();
    }

    @Test
    void formatsDurationsFromSeconds() {
        assertThat(ReportTextSanitizer.duration(3661)).isEqualTo("1h 01m");
        assertThat(ReportTextSanitizer.duration(59)).isEqualTo("0h 00m");
        assertThat(ReportTextSanitizer.duration(-5)).isEqualTo("0h 00m");
    }
}
