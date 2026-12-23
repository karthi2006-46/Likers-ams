package com.likers.ams.attendance;

import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The single source of attendance day math (Policy v3.2 sections 4.2-4.5 and
 * 4.11). Every caller - dashboards, history, reports, clock-out evaluation -
 * must use this service; do not duplicate these formulas elsewhere.
 */
@Service
public class AttendanceCalculationService {
    /** Policy 4.2 default required net work for a fixed shift (8 hours). */
    public static final int DEFAULT_REQUIRED_NET_MINUTES = 480;
    /** Policy 4.4 daily break allowance (60 minutes). */
    public static final int DEFAULT_BREAK_ALLOWANCE_MINUTES = 60;
    /** Policy 4.5 overtime starts above 8 hours of net work. */
    public static final int OVERTIME_THRESHOLD_MINUTES = 480;

    @org.springframework.beans.factory.annotation.Value("${ams.attendance.default-required-net-minutes:480}")
    private int defaultRequiredNetMinutes = DEFAULT_REQUIRED_NET_MINUTES;

    @org.springframework.beans.factory.annotation.Value("${ams.attendance.default-break-allowance-minutes:60}")
    private int defaultBreakAllowanceMinutes = DEFAULT_BREAK_ALLOWANCE_MINUTES;

    public AttendanceMetrics calculate(
            ScheduleResponse schedule,
            AttendanceDayType dayType,
            List<AttendanceSession> sessions,
            List<AttendanceBreak> breaks,
            ZoneId companyZone,
            Instant now
    ) {
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        Map<Long, LocalDateTime> throughBySession = sessions.stream().collect(Collectors.toMap(
                AttendanceSession::getId,
                session -> session.getClockOutAtUtc() == null ? nowUtc : session.getClockOutAtUtc()
        ));

        long loginSeconds = 0;
        for (AttendanceSession session : sessions) {
            loginSeconds += nonNegativeSeconds(session.getClockInAtUtc(), throughBySession.get(session.getId()));
        }

        long breakSeconds = 0;
        for (AttendanceBreak attendanceBreak : breaks) {
            LocalDateTime sessionThrough = throughBySession.get(attendanceBreak.getAttendanceSession().getId());
            if (sessionThrough == null) {
                continue;
            }
            breakSeconds += breakSeconds(attendanceBreak, sessionThrough, nowUtc);
        }

        long netWorkSeconds = Math.max(0, loginSeconds - breakSeconds);
        long requiredNetSeconds = requiredNetSeconds(schedule);
        long breakAllowanceSeconds = breakAllowanceSeconds(schedule);
        long shortfallSeconds = Math.max(0, requiredNetSeconds - netWorkSeconds);
        long overtimeSeconds = Math.max(
                0,
                netWorkSeconds - Duration.ofMinutes(OVERTIME_THRESHOLD_MINUTES).toSeconds()
        );

        LocalDateTime firstClockIn = sessions.stream()
                .map(AttendanceSession::getClockInAtUtc)
                .min(LocalDateTime::compareTo)
                .orElse(null);
        LateResult late = firstClockIn == null
                ? new LateResult(false, 0)
                : lateResult(schedule, dayType, firstClockIn, companyZone);

        AttendanceTone netWorkTone = netWorkSeconds >= requiredNetSeconds
                ? AttendanceTone.GREEN
                : AttendanceTone.RED;
        AttendanceTone breakTone = breakSeconds > breakAllowanceSeconds
                ? AttendanceTone.RED
                : AttendanceTone.YELLOW;
        AttendanceTone lateTone = late.late() ? AttendanceTone.RED : AttendanceTone.NEUTRAL;
        AttendanceTone shortfallTone = shortfallSeconds > 0 ? AttendanceTone.RED : AttendanceTone.NEUTRAL;

        return new AttendanceMetrics(
                loginSeconds,
                breakSeconds,
                netWorkSeconds,
                requiredNetSeconds,
                breakAllowanceSeconds,
                shortfallSeconds,
                overtimeSeconds,
                late.late(),
                late.minutes(),
                netWorkTone,
                breakTone,
                lateTone,
                shortfallTone,
                AttendanceTone.NEUTRAL,
                late.late() ? "Late by " + late.minutes() + " min" : "On time",
                netWorkTone == AttendanceTone.GREEN ? "Required net work met" : "Below required net work",
                breakTone == AttendanceTone.RED ? "Over break allowance" : "Within break allowance",
                shortfallSeconds > 0 ? "Shortfall " + (shortfallSeconds / 60) + " min" : "No shortfall",
                overtimeSeconds > 0 ? "Overtime " + (overtimeSeconds / 60) + " min" : "No overtime",
                schedule == null
        );
    }

    public long requiredNetSeconds(ScheduleResponse schedule) {
        int minutes = schedule != null && schedule.requiredMinutes() != null
                ? schedule.requiredMinutes()
                : defaultRequiredNetMinutes;
        return Duration.ofMinutes(minutes).toSeconds();
    }

    public long breakAllowanceSeconds(ScheduleResponse schedule) {
        int minutes = schedule != null && schedule.breakAllowanceMinutes() != null
                ? schedule.breakAllowanceMinutes()
                : defaultBreakAllowanceMinutes;
        return Duration.ofMinutes(minutes).toSeconds();
    }

    /**
     * Duration of one break, bounded by its session's end (or now while the
     * session is open). Shared by day totals and per-break responses.
     */
    public long breakSeconds(AttendanceBreak attendanceBreak, LocalDateTime sessionThroughUtc, LocalDateTime nowUtc) {
        LocalDateTime breakThrough = attendanceBreak.getEndedAtUtc() == null
                ? sessionThroughUtc
                : attendanceBreak.getEndedAtUtc();
        if (breakThrough.isAfter(sessionThroughUtc)) {
            breakThrough = sessionThroughUtc;
        }
        if (attendanceBreak.getEndedAtUtc() == null && breakThrough.isAfter(nowUtc)) {
            breakThrough = nowUtc;
        }
        return nonNegativeSeconds(attendanceBreak.getStartedAtUtc(), breakThrough);
    }

    /**
     * Late rule (Policy 4.2): fixed shift only, measured from the shift start,
     * and late only when the clock-in is after start + admin-set grace. A null
     * grace means 0 minutes. Flexible schedules are never late.
     */
    public LateResult lateResult(
            ScheduleResponse schedule,
            AttendanceDayType dayType,
            LocalDateTime firstClockInUtc,
            ZoneId companyZone
    ) {
        if (dayType != AttendanceDayType.WORKING_DAY
                || schedule == null
                || schedule.scheduleType() != ScheduleType.FIXED
                || schedule.fixedStartTime() == null
                || firstClockInUtc == null) {
            return new LateResult(false, 0);
        }
        LocalTime scheduledStart = schedule.fixedStartTime();
        int graceMinutes = schedule.gracePeriodMinutes() == null ? 0 : schedule.gracePeriodMinutes();
        LocalTime threshold = scheduledStart.plusMinutes(graceMinutes);
        LocalTime firstClockIn = LocalTime.ofInstant(
                firstClockInUtc.toInstant(ZoneOffset.UTC),
                companyZone
        );

        if (!firstClockIn.isAfter(threshold)) {
            return new LateResult(false, 0);
        }
        long minutes = Duration.between(scheduledStart, firstClockIn).toMinutes();
        return new LateResult(true, Math.max(0, minutes));
    }

    private long nonNegativeSeconds(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            return 0;
        }
        Duration duration = Duration.between(start, end);
        return duration.isNegative() ? 0 : duration.toSeconds();
    }

    public record LateResult(boolean late, long minutes) {
    }
}
