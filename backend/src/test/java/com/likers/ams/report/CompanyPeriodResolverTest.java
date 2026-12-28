package com.likers.ams.report;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CompanyPeriodResolverTest {
    // 2026-12-05 09:30 IST
    private final CompanyPeriodResolver resolver = new CompanyPeriodResolver(
            Clock.fixed(Instant.parse("2026-12-05T04:00:00Z"), ZoneOffset.UTC),
            "Asia/Kolkata"
    );

    @Test
    void dailyUsesTheCompanyLocalToday() {
        var range = resolver.resolve(AttendanceReportPeriod.DAILY, null);
        assertThat(range.from()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(range.to()).isEqualTo(LocalDate.of(2026, 12, 5));
    }

    @Test
    void weeklyStartsOnMondayAndEndsOnSunday() {
        var range = resolver.resolve(AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 2));
        assertThat(range.from()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(range.to()).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void monthlyEndsOnTheLastDayIncludingLeapFebruary() {
        var range = resolver.resolve(AttendanceReportPeriod.MONTHLY, LocalDate.of(2028, 2, 10));
        assertThat(range.from()).isEqualTo(LocalDate.of(2028, 2, 1));
        assertThat(range.to()).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    void utcBoundsFollowTheCompanyOffset() {
        var range = resolver.resolve(AttendanceReportPeriod.DAILY, LocalDate.of(2026, 12, 5));
        // 00:00 IST = 18:30 UTC on the previous day.
        assertThat(range.fromUtcInclusive().toString()).isEqualTo("2026-12-04T18:30");
        assertThat(range.toUtcExclusive().toString()).isEqualTo("2026-12-05T18:30");
    }

    @Test
    void yearlyCoversTheCalendarYearIncludingALeapDay() {
        var leapYear = resolver.resolve(AttendanceReportPeriod.YEARLY, LocalDate.of(2028, 2, 10));
        assertThat(leapYear.from()).isEqualTo(LocalDate.of(2028, 1, 1));
        assertThat(leapYear.to()).isEqualTo(LocalDate.of(2028, 12, 31));
        leapYear.validate();

        var standardYear = resolver.resolve(AttendanceReportPeriod.YEARLY, LocalDate.of(2026, 6, 15));
        assertThat(standardYear.from()).isEqualTo(LocalDate.of(2026, 1, 1));
        assertThat(standardYear.to()).isEqualTo(LocalDate.of(2026, 12, 31));
        standardYear.validate();

        assertThat(leapYear.fromUtcInclusive().toString()).isEqualTo("2027-12-31T18:30");
        assertThat(leapYear.toUtcExclusive().toString()).isEqualTo("2028-12-31T18:30");
    }

    @Test
    void rangesOver92DaysAreRejected() {
        var range = resolver.resolve(AttendanceReportPeriod.DAILY, LocalDate.of(2026, 1, 1));
        var longRange = new CompanyPeriodResolver.ReportPeriodRange(
                AttendanceReportPeriod.DAILY, range.from(), range.from().plusDays(93), range.zone());
        assertThatThrownBy(longRange::validate).hasMessageContaining("92");
    }
}
