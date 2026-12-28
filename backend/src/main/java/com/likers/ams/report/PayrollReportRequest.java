package com.likers.ams.report;

import java.time.LocalDate;
import java.util.List;

/** Filters for the payroll attendance report. A custom range wins over period + date. */
public record PayrollReportRequest(
        List<Long> employeeIds,
        AttendanceReportPeriod period,
        LocalDate date,
        LocalDate from,
        LocalDate to
) {
    public LocalDate resolvedFrom() {
        if (from != null) {
            return from;
        }
        if (period == null || date == null) {
            throw new ReportRangeException("Choose a period and date, or a custom from/to range.");
        }
        return switch (period) {
            case DAILY -> date;
            case WEEKLY -> date.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
            case MONTHLY -> date.withDayOfMonth(1);
            case YEARLY -> date.withDayOfYear(1);
        };
    }

    public LocalDate resolvedTo() {
        if (to != null) {
            return to;
        }
        LocalDate start = resolvedFrom();
        return switch (period) {
            case DAILY -> start;
            case WEEKLY -> start.plusDays(6);
            case MONTHLY -> start.withDayOfMonth(start.lengthOfMonth());
            case YEARLY -> start.withDayOfYear(start.lengthOfYear());
        };
    }
}
