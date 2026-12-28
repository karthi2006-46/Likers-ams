package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceHistoryValidationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;

/**
 * One range rule for every period filter (tasks, approvals, notifications).
 * Boundaries are company-local dates; "today" comes from the server clock, never
 * from the browser.
 */
@Component
public class CompanyPeriodResolver {
    private final Clock clock;
    private final String companyTimeZone;

    public CompanyPeriodResolver(
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    public ReportPeriodRange resolve(AttendanceReportPeriod period, LocalDate date) {
        AttendanceReportPeriod effective = period == null ? AttendanceReportPeriod.DAILY : period;
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDate anchor = date == null ? LocalDate.ofInstant(clock.instant(), zone) : date;
        LocalDate from = switch (effective) {
            case DAILY -> anchor;
            case WEEKLY -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTHLY -> anchor.withDayOfMonth(1);
            case YEARLY -> anchor.withDayOfYear(1);
        };
        LocalDate to = switch (effective) {
            case DAILY -> from;
            case WEEKLY -> from.plusDays(6);
            case MONTHLY -> from.withDayOfMonth(from.lengthOfMonth());
            case YEARLY -> from.withDayOfYear(from.lengthOfYear());
        };
        return new ReportPeriodRange(effective, from, to, zone);
    }

    public record ReportPeriodRange(
            AttendanceReportPeriod period,
            LocalDate from,
            LocalDate to,
            ZoneId zone
    ) {
        public void validate() {
            if (from == null || to == null || from.isAfter(to)) {
                throw new AttendanceHistoryValidationException("The report date range is invalid.");
            }
            // A leap year spans 366 days; the 92-day cap protects the other periods.
            int maxDays = period == AttendanceReportPeriod.YEARLY ? 366 : 92;
            if (to.toEpochDay() - from.toEpochDay() > maxDays) {
                throw new AttendanceHistoryValidationException(
                        "The report range is limited to " + maxDays + " days.");
            }
        }

        /** Inclusive UTC start for timestamp columns such as requested_at_utc. */
        public LocalDateTime fromUtcInclusive() {
            return from.atStartOfDay(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }

        /** Exclusive UTC end for timestamp columns such as requested_at_utc. */
        public LocalDateTime toUtcExclusive() {
            return to.plusDays(1).atStartOfDay(zone).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        }
    }
}
