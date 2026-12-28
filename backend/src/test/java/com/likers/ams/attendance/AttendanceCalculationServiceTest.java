package com.likers.ams.attendance;

import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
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
    void flexibleThreeSessionsDeductAllBreaksAndComputeOvertimeAboveRequiredMinutes() {
        AttendanceSession first = session(1L, ist("08:00"), ist("12:00"));
        AttendanceSession second = session(2L, ist("13:00"), ist("17:00"));
        AttendanceSession third = session(3L, ist("18:00"), ist("23:00"));
        AttendanceMetrics metrics = service.calculate(
                flexibleSchedule(480, 60),
                AttendanceDayType.WORKING_DAY,
                List.of(first, second, third),
                List.of(
                        breakOf(1L, first, ist("09:00"), ist("09:30")),
                        breakOf(2L, second, ist("14:00"), ist("14:45")),
                        breakOf(3L, third, ist("20:00"), ist("20:45"))
                ),
                KOLKATA,
                NOW
        );

        assertThat(metrics.loginSeconds()).isEqualTo(hours(13));
        assertThat(metrics.breakSeconds()).isEqualTo(minutes(120));
        assertThat(metrics.netWorkSeconds()).isEqualTo(hours(11));
        assertThat(metrics.breakTone()).isEqualTo(AttendanceTone.RED);
        assertThat(metrics.overtimeSeconds()).isEqualTo(hours(3));
        assertThat(metrics.shortfallSeconds()).isZero();
        assertThat(metrics.late()).isFalse();
        assertThat(metrics.lateMinutes()).isZero();
    }

    @Test
    void flexibleOvertimeIsMeasuredFromTheSchedulesRequiredMinutes() {
        AttendanceSession session = session(1L, ist("09:00"), ist("17:00"));
        AttendanceMetrics metrics = service.calculate(
                flexibleSchedule(240, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(),
                KOLKATA,
                NOW
        );

        assertThat(metrics.requiredNetSeconds()).isEqualTo(minutes(240));
        assertThat(metrics.netWorkSeconds()).isEqualTo(hours(8));
        assertThat(metrics.overtimeSeconds()).isEqualTo(hours(4));
        assertThat(metrics.late()).isFalse();
    }

    @Test
    void midnightRolloverEarlySignInIsNotLateAndEarlyTimeCountsTowardOvertime() {
        // 00:05 IST on 2026-12-06, fixed shift starting 09:00 IST.
        LocalDateTime earlyIn = LocalDate.of(2026, 12, 6).atTime(0, 5)
                .atZone(KOLKATA).withZoneSameInstant(java.time.ZoneOffset.UTC).toLocalDateTime();
        LocalDateTime endOfDay = LocalDate.of(2026, 12, 6).atTime(23, 59, 59)
                .atZone(KOLKATA).withZoneSameInstant(java.time.ZoneOffset.UTC).toLocalDateTime();
        AttendanceSession session = session(1L, earlyIn, endOfDay);
        AttendanceMetrics metrics = service.calculate(
                fixedSchedule(10, null),
                AttendanceDayType.WORKING_DAY,
                List.of(session),
                List.of(breakOf(1L, session, ist("13:00"), ist("14:00"))),
                KOLKATA,
                NOW
        );

        assertThat(metrics.late()).isFalse();
        assertThat(metrics.lateMinutes()).isZero();
        // 00:05-23:59:59 = 23h54m59s login minus 60m break = 22h54m59s net;
        // overtime = 22h54m59s - 8h = 14h54m59s (the early 00:05-09:00 window counts).
        assertThat(metrics.loginSeconds()).isEqualTo(23 * 3600L + 54 * 60 + 59);
        assertThat(metrics.netWorkSeconds()).isEqualTo(metrics.loginSeconds() - 3600);
        assertThat(metrics.overtimeSeconds()).isEqualTo(metrics.netWorkSeconds() - 8 * 3600L);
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
