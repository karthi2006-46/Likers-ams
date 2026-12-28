package com.likers.ams.attendance;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.task.TaskTimerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceAutoCloseJobTest {
    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final Long EMPLOYEE_ID = 42L;
    private static final LocalDate WORKDAY = LocalDate.of(2026, 12, 5);
    /** 23:59:59 Asia/Kolkata on WORKDAY. */
    private static final LocalDateTime CLOSE_UTC = LocalDateTime.of(2026, 12, 5, 18, 29, 59);
    private static final Instant AFTER_CLOSE = Instant.parse("2026-12-05T18:30:05Z");
    private final AttendanceCalculationService calculationService = new AttendanceCalculationService();

    @Mock private AttendanceSessionRepository attendanceSessionRepository;
    @Mock private AttendanceBreakRepository attendanceBreakRepository;
    @Mock private AttendanceManagementService attendanceManagementService;
    @Mock private TaskTimerService taskTimerService;
    @Mock private AuditLogService auditLogService;
    @Mock private NotificationService notificationService;

    private AttendanceAutoCloseJob job;

    @BeforeEach
    void setUp() {
        job = job(Clock.fixed(AFTER_CLOSE, ZoneOffset.UTC));
    }

    private AttendanceAutoCloseJob job(Clock clock) {
        return new AttendanceAutoCloseJob(
                attendanceSessionRepository,
                attendanceBreakRepository,
                attendanceManagementService,
                taskTimerService,
                auditLogService,
                notificationService,
                clock,
                "Asia/Kolkata",
                "23:59:59"
        );
    }

    @Test
    void fixedOpenSessionIsClosedAt235959WithCorrectNetWorkAndOvertime() {
        AttendanceSession session = session(701L, ist("09:00"), null);
        List<AttendanceBreak> breaks = List.of(
                breakOf(1L, session, ist("13:00"), ist("14:00")));
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(session));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, WORKDAY))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(breaks);
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        stubRealEvaluation(fixedSchedule(), List.of(session), breaks);

        job.closeExpiredSessions();

        assertThat(session.getClockOutAtUtc()).isEqualTo(CLOSE_UTC);
        assertThat(session.getClockOutSource()).isEqualTo(AttendanceAutoCloseJob.AUTO_CLOSE_SOURCE);
        assertThat(session.getAutoClosedAtUtc()).isEqualTo(AFTER_CLOSE.atOffset(ZoneOffset.UTC).toLocalDateTime());
        assertThat(session.getAutoClosePolicyVersion())
                .isEqualTo(AttendanceAutoCloseJob.POLICY_VERSION);
        assertThat(session.getAttendanceDayStatus()).isEqualTo(AttendanceDayStatus.PRESENT.name());
        assertThat(session.isNeedsReview()).isFalse();
        verify(taskTimerService).stopForAutoClose(EMPLOYEE_ID, 701L, CLOSE_UTC);
        verify(auditLogService).record(
                eq(EMPLOYEE_ID), eq("ATTENDANCE_AUTO_CLOSED"), eq("ATTENDANCE_SESSION"),
                eq("701"), anyMap(), anyMap(), anyString());
        verify(notificationService).notifyEmployee(
                EMPLOYEE_ID,
                "ATTENDANCE",
                "Attendance auto-closed",
                "Your attendance for " + WORKDAY + " was closed automatically at 23:59.",
                "ATTENDANCE_AUTO_CLOSE:" + EMPLOYEE_ID + ":" + WORKDAY
        );
        verify(attendanceManagementService).reevaluateAttendance(eq(session), eq(breaks), any());
        // 09:00-23:59:59 IST = 14h59m59s login minus 60m break = 13h59m59s net,
        // overtime = 13h59m59s - 8h = 5h59m59s.
        assertThat(calculationService.calculate(
                fixedSchedule(), AttendanceDayType.WORKING_DAY, List.of(session), breaks,
                KOLKATA, AFTER_CLOSE).overtimeSeconds())
                .isEqualTo((14 * 3600L + 59 * 60 + 59) - 3600 - 8 * 3600);
    }

    @Test
    void flexibleWithTwoClosedSessionsPlusOneOpenClosesOnlyTheOpenOneAndTotalsAreCorrect() {
        AttendanceSession first = session(701L, ist("09:00"), ist("13:00"));
        AttendanceSession second = session(702L, ist("14:00"), ist("18:00"));
        AttendanceSession open = session(703L, ist("19:00"), null);
        List<AttendanceBreak> sessionBreaks = List.of();
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(open));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, WORKDAY))
                .thenReturn(List.of(first, second, open));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(sessionBreaks);
        when(attendanceSessionRepository.saveAndFlush(open)).thenReturn(open);
        stubRealEvaluation(flexibleSchedule(), List.of(first, second, open), sessionBreaks);

        job.closeExpiredSessions();

        assertThat(open.getClockOutAtUtc()).isEqualTo(CLOSE_UTC);
        assertThat(open.getClockOutSource()).isEqualTo("AUTO_CLOSE");
        assertThat(first.getClockOutAtUtc()).isEqualTo(ist("13:00"));
        assertThat(second.getClockOutAtUtc()).isEqualTo(ist("18:00"));
        assertThat(first.getClockOutSource()).isEqualTo("EMPLOYEE_WEB");
        AttendanceMetrics totals = calculationService.calculate(
                flexibleSchedule(), AttendanceDayType.WORKING_DAY,
                List.of(first, second, open), sessionBreaks, KOLKATA, AFTER_CLOSE);
        assertThat(totals.loginSeconds()).isEqualTo(4 * 3600L + 4 * 3600L + (4 * 3600L + 59 * 60 + 59));
        assertThat(totals.netWorkSeconds()).isEqualTo(totals.loginSeconds());
        assertThat(totals.overtimeSeconds()).isEqualTo(totals.loginSeconds() - 8 * 3600L);
        assertThat(totals.late()).isFalse();
    }

    @Test
    void openBreakAndRunningTaskTimerCloseAtTheSameMoment() {
        AttendanceSession session = session(701L, ist("09:00"), null);
        AttendanceBreak openBreak = breakOf(10L, session, ist("23:50"), null);
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(session));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(openBreak));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, WORKDAY))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of(openBreak));
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        stubRealEvaluation(flexibleSchedule(), List.of(session), List.of(openBreak));

        job.closeExpiredSessions();

        assertThat(openBreak.getEndedAtUtc()).isEqualTo(CLOSE_UTC);
        assertThat(openBreak.getEndSource()).isEqualTo("AUTO_CLOSE");
        verify(taskTimerService).stopForAutoClose(EMPLOYEE_ID, 701L, CLOSE_UTC);
        assertThat(session.getClockOutAtUtc()).isEqualTo(CLOSE_UTC);
    }

    @Test
    void secondRunIsANoOpWithoutDuplicateNotificationOrChangedTimes() {
        AttendanceSession session = session(701L, ist("09:00"), null);
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(session));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, WORKDAY))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        stubRealEvaluation(flexibleSchedule(), List.of(session), List.of());

        job.closeExpiredSessions();
        LocalDateTime firstClose = session.getClockOutAtUtc();
        LocalDateTime firstAutoClosedAt = session.getAutoClosedAtUtc();
        job.closeExpiredSessions();

        assertThat(session.getClockOutAtUtc()).isEqualTo(firstClose);
        assertThat(session.getAutoClosedAtUtc()).isEqualTo(firstAutoClosedAt);
        verify(attendanceSessionRepository, times(1)).saveAndFlush(session);
        verify(notificationService, times(1)).notifyEmployee(
                anyLong(), anyString(), anyString(), anyString(),
                eq("ATTENDANCE_AUTO_CLOSE:" + EMPLOYEE_ID + ":" + WORKDAY));
    }

    @Test
    void catchUpAfterDowntimeClosesSessionFromThreeDaysAgoAtItsOwnWorkdayEnd() {
        LocalDate oldWorkday = WORKDAY.minusDays(3);
        AttendanceSession session = session(700L, ist(oldWorkday, "09:00"), null);
        session.setWorkday(oldWorkday);
        LocalDateTime expectedClose = LocalDateTime.of(oldWorkday, LocalTime.of(18, 29, 59));
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(session));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, oldWorkday))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        stubRealEvaluation(flexibleSchedule(), List.of(session), List.of());

        job.closeExpiredSessions();

        assertThat(session.getClockOutAtUtc()).isEqualTo(expectedClose);
        verify(notificationService).notifyEmployee(
                EMPLOYEE_ID,
                "ATTENDANCE",
                "Attendance auto-closed",
                "Your attendance for " + oldWorkday + " was closed automatically at 23:59.",
                "ATTENDANCE_AUTO_CLOSE:" + EMPLOYEE_ID + ":" + oldWorkday
        );
    }

    @Test
    void startupRunClosesExpiredSessions() {
        AttendanceSession session = session(701L, ist("09:00"), null);
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(session));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, WORKDAY))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        stubRealEvaluation(flexibleSchedule(), List.of(session), List.of());

        job.run(null);

        assertThat(session.getClockOutAtUtc()).isEqualTo(CLOSE_UTC);
    }

    @Test
    void signInAt235930IsClosedByThe235959Job() {
        job = job(Clock.fixed(CLOSE_UTC.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        AttendanceSession session = session(701L, ist("23:59:30"), null);
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(session));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, WORKDAY))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        stubRealEvaluation(flexibleSchedule(), List.of(session), List.of());

        job.closeExpiredSessions();

        assertThat(session.getClockOutAtUtc()).isEqualTo(CLOSE_UTC);
        assertThat(session.getClockOutAtUtc()).isAfter(session.getClockInAtUtc());
        assertThat(session.getAutoClosedAtUtc()).isEqualTo(CLOSE_UTC);
    }

    @Test
    void sessionExpiryBeforeEndOfDayDoesNotClockOut() {
        // An expired session (e.g. past session timeout) before 23:59:59 stays open.
        Instant beforeClose = Instant.parse("2026-12-05T17:30:00Z"); // 23:00 IST
        job = job(Clock.fixed(beforeClose, ZoneOffset.UTC));
        AttendanceSession session = session(701L, ist("09:00"), null);
        when(attendanceSessionRepository.findOpenSessionsNotAutoClosed()).thenReturn(List.of(session));

        job.closeExpiredSessions();

        assertThat(session.getClockOutAtUtc()).isNull();
        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verifyNoInteractions(taskTimerService, notificationService);
    }

    private void stubRealEvaluation(
            ScheduleResponse schedule,
            List<AttendanceSession> daySessions,
            List<AttendanceBreak> breaks
    ) {
        when(attendanceManagementService.reevaluateAttendance(any(), any(), any()))
                .thenAnswer(invocation -> {
                    AttendanceSession target = invocation.getArgument(0);
                    List<AttendanceBreak> sessionBreaks = invocation.getArgument(1);
                    LocalDateTime nowUtc = invocation.getArgument(2);
                    AttendanceMetrics metrics = calculationService.calculate(
                            schedule, AttendanceDayType.WORKING_DAY, daySessions,
                            sessionBreaks.isEmpty() ? breaks : sessionBreaks,
                            KOLKATA, nowUtc.toInstant(ZoneOffset.UTC));
                    return new AttendanceManagementService.AttendanceEvaluation(
                            metrics.netWorkSeconds() <= 0
                                    ? AttendanceDayStatus.ABSENT : AttendanceDayStatus.PRESENT,
                            metrics.late(),
                            metrics.late() ? "Clock-in beyond grace period" : null,
                            "1.1",
                            metrics.netWorkSeconds(),
                            metrics.breakSeconds() / 60
                    );
                });
    }

    private ScheduleResponse fixedSchedule() {
        return new ScheduleResponse(
                17L, "Fixed 9-18", ScheduleType.FIXED,
                LocalTime.of(9, 0), LocalTime.of(18, 0), 480,
                null, null, 10, 60, List.of(1, 2, 3, 4, 5, 6, 7), true,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private ScheduleResponse flexibleSchedule() {
        return new ScheduleResponse(
                18L, "Flexible", ScheduleType.FLEXIBLE_DAILY,
                null, null, 480, null, null, null, 60,
                List.of(1, 2, 3, 4, 5, 6, 7), true,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private AttendanceSession session(Long id, LocalDateTime clockIn, LocalDateTime clockOut) {
        return session(id, WORKDAY, clockIn, clockOut);
    }

    private AttendanceSession session(
            Long id, LocalDate workday, LocalDateTime clockIn, LocalDateTime clockOut
    ) {
        AttendanceSession session = new AttendanceSession();
        session.setId(id);
        com.likers.ams.auth.EmployeeAccount employee = new com.likers.ams.auth.EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        session.setEmployee(employee);
        session.setWorkday(workday);
        session.setClockInAtUtc(clockIn);
        session.setClockOutAtUtc(clockOut);
        session.setClockInSource("EMPLOYEE_WEB");
        session.setClockOutSource(clockOut == null ? null : "EMPLOYEE_WEB");
        session.setTimezoneId("Asia/Kolkata");
        session.setCreatedAtUtc(clockIn);
        session.setUpdatedAtUtc(clockIn);
        return session;
    }

    private AttendanceBreak breakOf(Long id, AttendanceSession session, LocalDateTime start, LocalDateTime end) {
        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setId(id);
        attendanceBreak.setAttendanceSession(session);
        attendanceBreak.setEmployee(session.getEmployee());
        attendanceBreak.setStartedAtUtc(start);
        attendanceBreak.setEndedAtUtc(end);
        attendanceBreak.setStartSource("EMPLOYEE_WEB");
        attendanceBreak.setEndSource(end == null ? null : "EMPLOYEE_WEB");
        return attendanceBreak;
    }

    private LocalDateTime ist(String time) {
        return ist(WORKDAY, time);
    }

    private LocalDateTime ist(LocalDate workday, String time) {
        return workday.atTime(LocalTime.parse(time))
                .atZone(KOLKATA)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }
}
