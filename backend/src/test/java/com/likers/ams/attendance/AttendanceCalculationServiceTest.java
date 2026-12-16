package com.likers.ams.attendance;

import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Policy v3.2 worked examples (section 4.12) for the shared calculation service.
 */
class AttendanceCalculationServiceTest {
    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z");

    private final AttendanceCalculationService service = new AttendanceCalculationService();

    @Test
    void example1WithinGraceIsOnTime() {
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session(1L, ist("09:08"), null)),
                List.of(),
                KOLKATA,
                NOW
        );

        assertThat(metrics.late()).isFalse();
        assertThat(metrics.lateMinutes()).isZero();
        assertThat(metrics.lateTone()).isEqualTo(AttendanceTone.NEUTRAL);
        assertThat(metrics.lateLabel()).isEqualTo("On time");
    }

    @Test
    void example1BeyondGraceIsLateMeasuredFromShiftStart() {
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session(1L, ist("09:11"), null)),
                List.of(),
                KOLKATA,
                NOW
        );

        assertThat(metrics.late()).isTrue();
        assertThat(metrics.lateMinutes()).isEqualTo(11);
        assertThat(metrics.lateTone()).isEqualTo(AttendanceTone.RED);
        assertThat(metrics.lateLabel()).isEqualTo("Late by 11 min");
    }

    @Test
    void example2FullShiftWithSixtyMinuteBreakIsEightGreenHours() {
        AttendanceSession session = session(1L, ist("09:00"), ist("18:00"));
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(breakOf(1L, session, ist("12:00"), ist("13:00"))),
                KOLKATA,
                NOW
        );

        assertThat(metrics.loginSeconds()).isEqualTo(hours(9));
        assertThat(metrics.breakSeconds()).isEqualTo(minutes(60));
        assertThat(metrics.netWorkSeconds()).isEqualTo(hours(8));
        assertThat(metrics.netWorkTone()).isEqualTo(AttendanceTone.GREEN);
        assertThat(metrics.breakTone()).isEqualTo(AttendanceTone.YELLOW);
        assertThat(metrics.overtimeSeconds()).isZero();
        assertThat(metrics.shortfallSeconds()).isZero();
    }

    @Test
    void example3ShortDayShowsRedNetWorkAndThirtyMinuteShortfall() {
        AttendanceSession session = session(1L, ist("09:00"), ist("17:30"));
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(breakOf(1L, session, ist("12:00"), ist("13:00"))),
                KOLKATA,
                NOW
        );

        assertThat(metrics.netWorkSeconds()).isEqualTo(minutes(450));
        assertThat(metrics.netWorkTone()).isEqualTo(AttendanceTone.RED);
        assertThat(metrics.shortfallSeconds()).isEqualTo(minutes(30));
        assertThat(metrics.shortfallTone()).isEqualTo(AttendanceTone.RED);
        assertThat(metrics.shortfallLabel()).isEqualTo("Shortfall 30 min");
    }

    @Test
    void example4LongDayHasTwoOvertimeHours() {
        AttendanceSession session = session(1L, ist("09:00"), ist("20:00"));
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(breakOf(1L, session, ist("12:00"), ist("13:00"))),
                KOLKATA,
                NOW
        );

        assertThat(metrics.netWorkSeconds()).isEqualTo(hours(10));
        assertThat(metrics.overtimeSeconds()).isEqualTo(hours(2));
        assertThat(metrics.overtimeTone()).isEqualTo(AttendanceTone.NEUTRAL);
        assertThat(metrics.overtimeLabel()).isEqualTo("Overtime 120 min");
    }

    @Test
    void example5ExcessBreakIsRedAndStillExcludedFromNetWork() {
        AttendanceSession session = session(1L, ist("09:00"), ist("18:00"));
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(
                        breakOf(1L, session, ist("10:00"), ist("10:15")),
                        breakOf(2L, session, ist("11:00"), ist("11:15")),
                        breakOf(3L, session, ist("12:00"), ist("12:45"))
                ),
                KOLKATA,
                NOW
        );

        assertThat(metrics.breakSeconds()).isEqualTo(minutes(75));
        assertThat(metrics.breakTone()).isEqualTo(AttendanceTone.RED);
        assertThat(metrics.breakLabel()).isEqualTo("Over break allowance");
        assertThat(metrics.netWorkSeconds()).isEqualTo(minutes(465));
        assertThat(metrics.netWorkTone()).isEqualTo(AttendanceTone.RED);
    }

    @Test
    void example6FlexibleTwoSessionsSumToEightGreenHoursWithoutLate() {
        AttendanceSession morning = session(1L, ist("09:00"), ist("13:00"));
        AttendanceSession evening = session(2L, ist("15:00"), ist("20:00"));
        AttendanceMetrics metrics = service.calculate(
                flexibleSchedule(480, null),
                AttendanceDayType.WORKING_DAY,
                List.of(morning, evening),
                List.of(
                        breakOf(1L, morning, ist("10:00"), ist("10:30")),
                        breakOf(2L, evening, ist("16:00"), ist("16:30"))
                ),
                KOLKATA,
                NOW
        );

        assertThat(metrics.loginSeconds()).isEqualTo(hours(9));
        assertThat(metrics.breakSeconds()).isEqualTo(minutes(60));
        assertThat(metrics.netWorkSeconds()).isEqualTo(hours(8));
        assertThat(metrics.netWorkTone()).isEqualTo(AttendanceTone.GREEN);
        assertThat(metrics.late()).isFalse();
        assertThat(metrics.lateMinutes()).isZero();
    }

    @Test
    void breakAllowanceComesFromTheSchedule() {
        AttendanceSession session = session(1L, ist("09:00"), ist("18:00"));
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, 45),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(breakOf(1L, session, ist("12:00"), ist("13:00"))),
                KOLKATA,
                NOW
        );

        assertThat(metrics.breakAllowanceSeconds()).isEqualTo(minutes(45));
        assertThat(metrics.breakTone()).isEqualTo(AttendanceTone.RED);
    }

    @Test
    void requiredNetWorkComesFromTheScheduleForPartTime() {
        AttendanceSession session = session(1L, ist("09:00"), ist("11:00"));
        AttendanceMetrics metrics = service.calculate(
                flexibleSchedule(240, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(),
                KOLKATA,
                NOW
        );

        assertThat(metrics.requiredNetSeconds()).isEqualTo(minutes(240));
        assertThat(metrics.shortfallSeconds()).isEqualTo(minutes(120));
    }

    @Test
    void openBreakIsCountedUntilNow() {
        AttendanceSession session = session(1L, ist("09:00"), null);
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(breakOf(1L, session, LocalDateTime.of(2026, 12, 5, 12, 0), null)),
                KOLKATA,
                Instant.parse("2026-12-05T15:00:00Z")
        );

        assertThat(metrics.breakSeconds()).isGreaterThan(0);
    }

    private ScheduleResponse fixedSchedule(Integer graceMinutes, Integer breakAllowanceMinutes) {
        return new ScheduleResponse(
                17L,
                "Fixed 9-18",
                ScheduleType.FIXED,
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                null,
                null,
                null,
                graceMinutes,
                breakAllowanceMinutes,
                List.of(1, 2, 3, 4, 5),
                true,
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private ScheduleResponse flexibleSchedule(Integer requiredMinutes, Integer breakAllowanceMinutes) {
        return new ScheduleResponse(
                18L,
                "Flexible",
                ScheduleType.FLEXIBLE_DAILY,
                null,
                null,
                requiredMinutes,
                null,
                null,
                null,
                breakAllowanceMinutes,
                List.of(1, 2, 3, 4, 5),
                true,
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private AttendanceSession session(Long id, LocalDateTime clockIn, LocalDateTime clockOut) {
        AttendanceSession session = new AttendanceSession();
        session.setId(id);
        session.setClockInAtUtc(clockIn);
        session.setClockOutAtUtc(clockOut);
        return session;
    }

    private AttendanceBreak breakOf(
            Long id,
            AttendanceSession session,
            LocalDateTime startedAt,
            LocalDateTime endedAt
    ) {
        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setId(id);
        attendanceBreak.setAttendanceSession(session);
        attendanceBreak.setStartedAtUtc(startedAt);
        attendanceBreak.setEndedAtUtc(endedAt);
        return attendanceBreak;
    }

    /** Company-local (Asia/Kolkata) time to the UTC instant Hibernate stores. */
    private LocalDateTime ist(String time) {
        return java.time.LocalDate.of(2026, 12, 5)
                .atTime(LocalTime.parse(time))
                .atZone(KOLKATA)
                .withZoneSameInstant(java.time.ZoneOffset.UTC)
                .toLocalDateTime();
    }

    private long hours(long value) {
        return value * 3600;
    }

    private long minutes(long value) {
        return value * 60;
    }
}
