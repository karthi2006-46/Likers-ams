package com.likers.ams.workreport;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceCalculationService;
import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.attendance.AttendanceDayType;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** Mock-only tests for the attendance section of the daily work report email. */
@ExtendWith(MockitoExtension.class)
class WorkReportAttendanceReaderTest {
    private static final Instant NOW = Instant.parse("2026-12-29T14:00:00Z"); // 19:30 IST
    private static final LocalDate DAY = LocalDate.of(2026, 12, 29);
    private static final Long EMPLOYEE_ID = 42L;

    @Mock private AttendanceCalendarService calendarService;
    @Mock private AttendanceSessionRepository sessionRepository;
    @Mock private AttendanceBreakRepository breakRepository;

    private WorkReportAttendanceReader reader;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        reader = new WorkReportAttendanceReader(
                calendarService, new AttendanceCalculationService(),
                sessionRepository, breakRepository,
                new CompanyPeriodResolver(clock, "Asia/Kolkata"));
    }

    @Test
    void formatsFixedDayWithLateAndOvertimeUsingSharedCalculator() {
        ScheduleResponse schedule = schedule("General Shift", ScheduleType.FIXED,
                java.time.LocalTime.of(9, 0), java.time.LocalTime.of(18, 0), 10);
        when(calendarService.scheduleFor(EMPLOYEE_ID, DAY)).thenReturn(schedule);
        when(calendarService.dayType(EMPLOYEE_ID, DAY, schedule)).thenReturn(AttendanceDayType.WORKING_DAY);
        when(sessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, DAY))
                .thenReturn(List.of(session(1L, utc("2026-12-29T03:41:00"), utc("2026-12-29T13:45:00"))));
        AttendanceBreak breakRecord = new AttendanceBreak();
        breakRecord.setId(9L);
        breakRecord.setAttendanceSession(sessionRef(1L));
        breakRecord.setStartedAtUtc(utc("2026-12-29T07:00:00"));
        breakRecord.setEndedAtUtc(utc("2026-12-29T08:00:00"));
        when(breakRepository.findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
                EMPLOYEE_ID, DAY)).thenReturn(List.of(breakRecord));

        WorkReportAttendanceReader.AttendanceData data = reader.read(EMPLOYEE_ID, DAY, NOW);

        assertThat(data.recorded()).isTrue();
        assertThat(data.scheduleLabel()).isEqualTo("General Shift (09:00 - 18:00)");
        assertThat(data.firstSignIn()).isEqualTo("09:11"); // late beyond 09:10 grace
        assertThat(data.lastSignOut()).isEqualTo("19:15");
        assertThat(data.loginTime()).isEqualTo("10h 04m");
        assertThat(data.breakTime()).isEqualTo("1h 00m");
        assertThat(data.netWorkTime()).isEqualTo("9h 04m");
        assertThat(data.lateBy()).isEqualTo("0h 11m");
        assertThat(data.overtime()).isEqualTo("1h 04m");
        assertThat(data.sessions()).isEmpty();
    }

    @Test
    void listsAllThreeSessionsForFlexibleSchedule() {
        ScheduleResponse schedule = schedule("Flexible", ScheduleType.FLEXIBLE_DAILY, null, null, null);
        when(calendarService.scheduleFor(EMPLOYEE_ID, DAY)).thenReturn(schedule);
        when(calendarService.dayType(EMPLOYEE_ID, DAY, schedule)).thenReturn(AttendanceDayType.WORKING_DAY);
        when(sessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, DAY))
                .thenReturn(List.of(
                        session(1L, utc("2026-12-29T03:00:00"), utc("2026-12-29T06:00:00")),
                        session(2L, utc("2026-12-29T07:00:00"), utc("2026-12-29T09:00:00")),
                        session(3L, utc("2026-12-29T10:00:00"), utc("2026-12-29T12:00:00"))));
        when(breakRepository.findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
                EMPLOYEE_ID, DAY)).thenReturn(List.of());

        WorkReportAttendanceReader.AttendanceData data = reader.read(EMPLOYEE_ID, DAY, NOW);

        assertThat(data.scheduleLabel()).isEqualTo("Flexible (Flexible hours)");
        assertThat(data.sessions()).containsExactly(
                "08:30 - 11:30", "12:30 - 14:30", "15:30 - 17:30");
        assertThat(data.loginTime()).isEqualTo("7h 00m");
        assertThat(data.netWorkTime()).isEqualTo("7h 00m");
        assertThat(data.lateBy()).isEqualTo("On time");
        assertThat(data.overtime()).isEqualTo("None");
    }

    @Test
    void showsStillSignedInWhenASessionIsOpen() {
        ScheduleResponse schedule = schedule("General Shift", ScheduleType.FIXED,
                java.time.LocalTime.of(9, 0), java.time.LocalTime.of(18, 0), 10);
        when(calendarService.scheduleFor(EMPLOYEE_ID, DAY)).thenReturn(schedule);
        when(calendarService.dayType(EMPLOYEE_ID, DAY, schedule)).thenReturn(AttendanceDayType.WORKING_DAY);
        when(sessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, DAY))
                .thenReturn(List.of(session(1L, utc("2026-12-29T03:30:00"), null)));
        when(breakRepository.findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
                EMPLOYEE_ID, DAY)).thenReturn(List.of());

        WorkReportAttendanceReader.AttendanceData data = reader.read(EMPLOYEE_ID, DAY, NOW);

        assertThat(data.firstSignIn()).isEqualTo("09:00");
        assertThat(data.lastSignOut()).isEqualTo("Still signed in");
        assertThat(data.loginTime()).isEqualTo("10h 30m");
        assertThat(data.netWorkTime()).isEqualTo("10h 30m");
        assertThat(data.overtime()).isEqualTo("2h 30m");
    }

    @Test
    void returnsNoAttendanceRecordedWhenThereAreNoSessions() {
        when(calendarService.scheduleFor(EMPLOYEE_ID, DAY)).thenReturn(null);
        when(calendarService.dayType(eq(EMPLOYEE_ID), eq(DAY), any())).thenReturn(AttendanceDayType.WORKING_DAY);
        when(sessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, DAY))
                .thenReturn(List.of());

        WorkReportAttendanceReader.AttendanceData data = reader.read(EMPLOYEE_ID, DAY, NOW);

        assertThat(data.recorded()).isFalse();
        assertThat(data.scheduleLabel()).isEqualTo("No attendance recorded");
        assertThat(data.sessions()).isEmpty();
        assertThat(reader.sentTime(NOW)).isEqualTo("29 Dec 2026, 19:30 Asia/Kolkata");
    }

    private ScheduleResponse schedule(String name, ScheduleType type,
                                      java.time.LocalTime start, java.time.LocalTime end, Integer grace) {
        return new ScheduleResponse(1L, name, type, start, end, 480, null, null,
                grace, 60, List.of(1, 2, 3, 4, 5, 6, 7), true, null, null);
    }

    private AttendanceSession session(Long id, LocalDateTime in, LocalDateTime out) {
        AttendanceSession session = new AttendanceSession();
        session.setId(id);
        session.setClockInAtUtc(in);
        session.setClockOutAtUtc(out);
        session.setTimezoneId("Asia/Kolkata");
        return session;
    }

    private AttendanceSession sessionRef(Long id) {
        AttendanceSession session = new AttendanceSession();
        session.setId(id);
        return session;
    }

    private LocalDateTime utc(String text) {
        return LocalDateTime.parse(text);
    }
}
