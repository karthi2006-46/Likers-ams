package com.likers.ams.workreport;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceCalculationService;
import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.attendance.AttendanceDayType;
import com.likers.ams.attendance.AttendanceMetrics;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.report.ReportTextSanitizer;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.likers.ams.report.AttendanceReportPeriod.DAILY;

/**
 * Reads the employee's attendance for one company-local day and converts the
 * shared AttendanceCalculationService metrics into display values for the
 * daily work report email. No attendance formulas are duplicated here.
 */
@Component
public class WorkReportAttendanceReader {
    private static final DateTimeFormatter CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter SENT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    private final AttendanceCalendarService calendarService;
    private final AttendanceCalculationService calculationService;
    private final AttendanceSessionRepository sessionRepository;
    private final AttendanceBreakRepository breakRepository;
    private final CompanyPeriodResolver periodResolver;

    public WorkReportAttendanceReader(
            AttendanceCalendarService calendarService,
            AttendanceCalculationService calculationService,
            AttendanceSessionRepository sessionRepository,
            AttendanceBreakRepository breakRepository,
            CompanyPeriodResolver periodResolver
    ) {
        this.calendarService = calendarService;
        this.calculationService = calculationService;
        this.sessionRepository = sessionRepository;
        this.breakRepository = breakRepository;
        this.periodResolver = periodResolver;
    }

    public record AttendanceData(
            boolean recorded,
            String scheduleLabel,
            String firstSignIn,
            String lastSignOut,
            List<String> sessions,
            String loginTime,
            String breakTime,
            String netWorkTime,
            String lateBy,
            String overtime
    ) {
        public static AttendanceData none() {
            return new AttendanceData(false, "No attendance recorded", "—", "—",
                    List.of(), "—", "—", "—", "On time", "None");
        }
    }

    public AttendanceData read(Long employeeId, LocalDate reportDate, Instant now) {
        ZoneId zone = periodResolver.resolve(DAILY, reportDate).zone();
        ScheduleResponse schedule = calendarService.scheduleFor(employeeId, reportDate);
        AttendanceDayType dayType = calendarService.dayType(employeeId, reportDate, schedule);
        List<AttendanceSession> sessions = sessionRepository
                .findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(employeeId, reportDate);
        if (sessions.isEmpty()) {
            return AttendanceData.none();
        }
        List<AttendanceBreak> breaks = breakRepository
                .findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
                        employeeId, reportDate);
        AttendanceMetrics metrics = calculationService.calculate(
                schedule, dayType, sessions, breaks, zone, now);

        LocalDateTime firstClockInUtc = sessions.stream()
                .map(AttendanceSession::getClockInAtUtc)
                .filter(java.util.Objects::nonNull)
                .min(Comparator.naturalOrder())
                .orElse(null);
        boolean stillSignedIn = sessions.stream()
                .anyMatch(session -> session.getClockOutAtUtc() == null);
        LocalDateTime lastClockOutUtc = sessions.stream()
                .map(AttendanceSession::getClockOutAtUtc)
                .filter(java.util.Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);

        List<String> sessionLines = new ArrayList<>();
        boolean flexible = schedule != null && schedule.scheduleType() != ScheduleType.FIXED;
        if (flexible) {
            for (AttendanceSession session : sessions) {
                String in = localTime(session.getClockInAtUtc(), zone);
                String out = session.getClockOutAtUtc() == null
                        ? "Still signed in" : localTime(session.getClockOutAtUtc(), zone);
                sessionLines.add(in + " - " + out);
            }
        }

        return new AttendanceData(
                true,
                scheduleLabel(schedule),
                firstClockInUtc == null ? "—" : localTime(firstClockInUtc, zone),
                stillSignedIn ? "Still signed in"
                        : (lastClockOutUtc == null ? "—" : localTime(lastClockOutUtc, zone)),
                sessionLines,
                ReportTextSanitizer.duration(metrics.loginSeconds()),
                ReportTextSanitizer.duration(metrics.breakSeconds()),
                ReportTextSanitizer.duration(metrics.netWorkSeconds()),
                metrics.late()
                        ? ReportTextSanitizer.duration(Duration.ofMinutes(metrics.lateMinutes()).toSeconds())
                        : "On time",
                metrics.overtimeSeconds() > 0
                        ? ReportTextSanitizer.duration(metrics.overtimeSeconds())
                        : "None"
        );
    }

    public String sentTime(Instant now) {
        ZoneId zone = periodResolver.resolve(DAILY, null).zone();
        return SENT_TIME_FORMAT.format(LocalDateTime.ofInstant(now, zone))
                + " " + zone.getId();
    }

    private String scheduleLabel(ScheduleResponse schedule) {
        if (schedule == null) {
            return "No schedule assigned";
        }
        if (schedule.scheduleType() == ScheduleType.FIXED) {
            if (schedule.fixedStartTime() != null && schedule.fixedEndTime() != null) {
                return schedule.name() + " (" + schedule.fixedStartTime() + " - "
                        + schedule.fixedEndTime() + ")";
            }
            return schedule.name();
        }
        return schedule.name() + " (Flexible hours)";
    }

    private String localTime(LocalDateTime utc, ZoneId zone) {
        LocalTime local = LocalTime.ofInstant(utc.toInstant(ZoneOffset.UTC), zone);
        return CLOCK_FORMAT.format(local);
    }
}
