package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceCalculationService;
import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.attendance.AttendanceDayType;
import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceMetrics;
import com.likers.ams.attendance.AttendanceResponse;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.attendance.AttendanceState;
import com.likers.ams.attendance.AttendanceTone;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.task.TaskAssignmentRepository;
import com.likers.ams.task.TaskExtensionRequestRepository;
import com.likers.ams.task.TaskTimerService;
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
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceReportServiceTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final LocalDate ANCHOR_DATE = LocalDate.parse("2026-12-02");

    @Mock
    private AttendanceSessionRepository attendanceSessionRepository;
    @Mock
    private AttendanceBreakRepository attendanceBreakRepository;
    @Mock
    private AttendanceManagementService attendanceManagementService;
    @Mock
    private AttendanceCalendarService calendarService;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private TaskAssignmentRepository taskAssignmentRepository;
    @Mock
    private TaskExtensionRequestRepository taskExtensionRequestRepository;
    @Mock
    private TaskTimerService taskTimerService;
    private final AttendanceCalculationService calculationService = new AttendanceCalculationService();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);

    private AttendanceReportService service;

    @BeforeEach
    void setUp() {
        service = new AttendanceReportService(
                attendanceSessionRepository,
                attendanceBreakRepository,
                attendanceManagementService,
                calendarService,
                calculationService,
                employeeAccountRepository,
                taskAssignmentRepository,
                taskExtensionRequestRepository,
                taskTimerService,
                clock,
                "Asia/Kolkata"
        );
    }

    @Test
    void weeklyReportAggregatesOnlyStoredSessionsAndTheirAttendanceDurations() {
        EmployeeAccount employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        employee.setEmployeeCode("EMP-42");
        employee.setFirstName("Ada");
        employee.setLastName("Lovelace");
        List<AttendanceSession> sessions = List.of(
                session(701L, employee, LocalDate.parse("2026-12-01")),
                session(702L, employee, LocalDate.parse("2026-12-03"))
        );
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                EMPLOYEE_ID, LocalDate.parse("2026-11-30"), LocalDate.parse("2026-12-06")
        )).thenReturn(sessions);
        when(attendanceManagementService.attendanceResponses(sessions)).thenReturn(List.of(
                response(701L, EMPLOYEE_ID, LocalDate.parse("2026-12-01"), 3600, 600),
                response(702L, EMPLOYEE_ID, LocalDate.parse("2026-12-03"), 3000, 900)
        ));

        AttendanceReportResponse report = service.attendanceReport(
                AttendanceReportPeriod.WEEKLY, ANCHOR_DATE, EMPLOYEE_ID
        );

        assertThat(report.from()).isEqualTo(LocalDate.parse("2026-11-30"));
        assertThat(report.to()).isEqualTo(LocalDate.parse("2026-12-06"));
        assertThat(report.totalSessions()).isEqualTo(2);
        assertThat(report.completedSessions()).isEqualTo(2);
        assertThat(report.totalWorkedSeconds()).isEqualTo(6600);
        assertThat(report.totalBreakSeconds()).isEqualTo(1500);
        assertThat(report.employees()).singleElement().satisfies(summary -> {
            assertThat(summary.employeeId()).isEqualTo(EMPLOYEE_ID);
            assertThat(summary.employeeName()).isEqualTo("Ada Lovelace");
            assertThat(summary.sessionCount()).isEqualTo(2);
            assertThat(summary.workedSeconds()).isEqualTo(6600);
            assertThat(summary.breakSeconds()).isEqualTo(1500);
        });
        verify(attendanceManagementService).attendanceResponses(sessions);
    }

    @Test
    void dailyAndMonthlyReportsUseCalendarPeriodBoundaries() {
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                EMPLOYEE_ID, ANCHOR_DATE, ANCHOR_DATE
        )).thenReturn(List.of());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                EMPLOYEE_ID, LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31")
        )).thenReturn(List.of());
        when(attendanceManagementService.attendanceResponses(List.of())).thenReturn(List.of());

        AttendanceReportResponse daily = service.attendanceReport(
                AttendanceReportPeriod.DAILY, ANCHOR_DATE, EMPLOYEE_ID
        );
        AttendanceReportResponse monthly = service.attendanceReport(
                AttendanceReportPeriod.MONTHLY, ANCHOR_DATE, EMPLOYEE_ID
        );

        assertThat(daily.from()).isEqualTo(ANCHOR_DATE);
        assertThat(daily.to()).isEqualTo(ANCHOR_DATE);
        assertThat(monthly.from()).isEqualTo(LocalDate.parse("2026-12-01"));
        assertThat(monthly.to()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(daily.totalSessions()).isZero();
        assertThat(monthly.totalSessions()).isZero();
    }

    @Test
    void payrollTotalsMatchTheSharedCalculationExample() {
        // Example 2: 09:00-18:00 with a 60-minute break = 8h net, no shortfall, no overtime.
        EmployeeAccount employee = employee();
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(calendarService.scheduleFor(eq(EMPLOYEE_ID), any())).thenReturn(fixedSchedule());
        when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any())).thenReturn(AttendanceDayType.WORKING_DAY);
        AttendanceSession session = session(701L, employee, ANCHOR_DATE);
        session.setClockInAtUtc(ist("09:00"));
        session.setClockOutAtUtc(ist("18:00"));
        session.setAttendanceDayStatus("PRESENT");
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, ANCHOR_DATE))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(List.of(701L)))
                .thenReturn(List.of(breakRecord(session, ist("12:00"), ist("13:00"))));

        PayrollReport report = service.payrollReport(
                new PayrollReportRequest(List.of(EMPLOYEE_ID), null, null, ANCHOR_DATE, ANCHOR_DATE),
                "admin"
        );

        PayrollReport.Row row = report.rows().get(0);
        assertThat(row.status()).isEqualTo(PayrollDayStatus.PRESENT);
        assertThat(row.netWorkSeconds()).isEqualTo(8 * 3600);
        assertThat(row.netWorkTone()).isEqualTo(AttendanceTone.GREEN);
        assertThat(row.breakTone()).isEqualTo(AttendanceTone.YELLOW);
        assertThat(row.overtimeSeconds()).isZero();
        assertThat(row.shortfallSeconds()).isZero();
        assertThat(report.totals().get(0).presentDays()).isEqualTo(1);
        assertThat(report.totals().get(0).netWorkSeconds()).isEqualTo(8 * 3600);
    }

    @Test
    void payrollMapsAllSixDayStatuses() {
        EmployeeAccount employee = employee();
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(calendarService.scheduleFor(eq(EMPLOYEE_ID), any())).thenReturn(fixedSchedule());
        when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any())).thenAnswer(invocation -> {
            LocalDate day = invocation.getArgument(1);
            if (day.equals(LocalDate.parse("2026-11-30"))) {
                return AttendanceDayType.LEAVE;
            }
            if (day.equals(LocalDate.parse("2026-12-01"))) {
                return AttendanceDayType.HOLIDAY;
            }
            if (day.equals(LocalDate.parse("2026-12-02"))) {
                return AttendanceDayType.WEEKLY_OFF;
            }
            return AttendanceDayType.WORKING_DAY;
        });
        AttendanceSession incomplete = session(702L, employee, LocalDate.parse("2026-12-04"));
        incomplete.setClockInAtUtc(ist("09:00"));
        incomplete.setAttendanceDayStatus("INCOMPLETE");
        AttendanceSession present = session(703L, employee, LocalDate.parse("2026-12-05"));
        present.setClockInAtUtc(ist("09:00"));
        present.setClockOutAtUtc(ist("18:00"));
        present.setAttendanceDayStatus("PRESENT");
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(eq(EMPLOYEE_ID), any()))
                .thenAnswer(invocation -> {
                    LocalDate day = invocation.getArgument(1);
                    if (day.equals(LocalDate.parse("2026-12-04"))) {
                        return List.of(incomplete);
                    }
                    if (day.equals(LocalDate.parse("2026-12-05"))) {
                        return List.of(present);
                    }
                    return List.of();
                });
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());

        PayrollReport report = service.payrollReport(
                new PayrollReportRequest(
                        List.of(EMPLOYEE_ID), null, null,
                        LocalDate.parse("2026-11-30"), LocalDate.parse("2026-12-05")),
                "admin"
        );

        assertThat(report.rows()).extracting(PayrollReport.Row::status).containsExactly(
                PayrollDayStatus.LEAVE,
                PayrollDayStatus.HOLIDAY,
                PayrollDayStatus.WEEKLY_OFF,
                PayrollDayStatus.ABSENT,
                PayrollDayStatus.INCOMPLETE,
                PayrollDayStatus.PRESENT
        );
    }

    @Test
    void payrollRowCopiesEveryDurationFromTheCalculationService() {
        EmployeeAccount employee = employee();
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(calendarService.scheduleFor(eq(EMPLOYEE_ID), any())).thenReturn(fixedSchedule());
        when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any())).thenReturn(AttendanceDayType.WORKING_DAY);
        AttendanceSession session = session(704L, employee, ANCHOR_DATE);
        session.setClockInAtUtc(ist("09:30"));
        session.setClockOutAtUtc(ist("19:30"));
        session.setAttendanceDayStatus("PRESENT");
        List<AttendanceBreak> breaks = List.of(breakRecord(session, ist("12:00"), ist("13:30")));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, ANCHOR_DATE))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(List.of(704L)))
                .thenReturn(breaks);
        AttendanceMetrics calculated = calculationService.calculate(
                fixedSchedule(), AttendanceDayType.WORKING_DAY, List.of(session), breaks,
                ZoneId.of("Asia/Kolkata"), clock.instant());

        PayrollReport.Row row = service.payrollReport(
                new PayrollReportRequest(List.of(EMPLOYEE_ID), null, null, ANCHOR_DATE, ANCHOR_DATE),
                "admin"
        ).rows().get(0);

        assertThat(row.lateSeconds()).isEqualTo(calculated.lateMinutes() * 60);
        assertThat(row.loginSeconds()).isEqualTo(calculated.loginSeconds());
        assertThat(row.netWorkSeconds()).isEqualTo(calculated.netWorkSeconds());
        assertThat(row.breakSeconds()).isEqualTo(calculated.breakSeconds());
        assertThat(row.overtimeSeconds()).isEqualTo(calculated.overtimeSeconds());
        assertThat(row.shortfallSeconds()).isEqualTo(calculated.shortfallSeconds());
        assertThat(row.netWorkTone()).isEqualTo(calculated.netWorkTone());
        assertThat(row.breakTone()).isEqualTo(calculated.breakTone());
    }

    @Test
    void attendanceReportSumsSeveralSessionsWithinOneWorkday() {
        EmployeeAccount employee = employee();
        List<AttendanceSession> sessions = List.of(
                session(701L, employee, ANCHOR_DATE),
                session(702L, employee, ANCHOR_DATE),
                session(703L, employee, ANCHOR_DATE)
        );
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                EMPLOYEE_ID, ANCHOR_DATE, ANCHOR_DATE
        )).thenReturn(sessions);
        when(attendanceManagementService.attendanceResponses(sessions)).thenReturn(List.of(
                response(701L, EMPLOYEE_ID, ANCHOR_DATE, 14400, 1800),
                response(702L, EMPLOYEE_ID, ANCHOR_DATE, 14400, 1800),
                response(703L, EMPLOYEE_ID, ANCHOR_DATE, 12600, 2700)
        ));

        AttendanceReportResponse report = service.attendanceReport(
                AttendanceReportPeriod.DAILY, ANCHOR_DATE, EMPLOYEE_ID
        );

        assertThat(report.totalSessions()).isEqualTo(3);
        assertThat(report.completedSessions()).isEqualTo(3);
        assertThat(report.totalWorkedSeconds()).isEqualTo(41400);
        assertThat(report.totalBreakSeconds()).isEqualTo(6300);
        assertThat(report.employees()).singleElement().satisfies(summary -> {
            assertThat(summary.sessionCount()).isEqualTo(3);
            assertThat(summary.completedSessionCount()).isEqualTo(3);
            assertThat(summary.workedSeconds()).isEqualTo(41400);
            assertThat(summary.breakSeconds()).isEqualTo(6300);
        });
    }

    @Test
    void payrollReportTotalsSeveralFlexibleSessionsInOneDayWithoutLate() {
        EmployeeAccount employee = employee();
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(calendarService.scheduleFor(eq(EMPLOYEE_ID), any())).thenReturn(flexibleSchedule());
        when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any())).thenReturn(AttendanceDayType.WORKING_DAY);

        AttendanceSession first = session(701L, employee, ANCHOR_DATE);
        first.setClockInAtUtc(ist("09:00"));
        first.setClockOutAtUtc(ist("13:00"));
        first.setAttendanceDayStatus("PRESENT");
        AttendanceSession second = session(702L, employee, ANCHOR_DATE);
        second.setClockInAtUtc(ist("14:00"));
        second.setClockOutAtUtc(ist("18:00"));
        second.setAttendanceDayStatus("PRESENT");
        AttendanceSession third = session(703L, employee, ANCHOR_DATE);
        third.setClockInAtUtc(ist("19:00"));
        third.setClockOutAtUtc(ist("23:00"));
        third.setAttendanceDayStatus("PRESENT");
        List<AttendanceSession> daySessions = List.of(first, second, third);
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, ANCHOR_DATE))
                .thenReturn(daySessions);
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(List.of(701L, 702L, 703L)))
                .thenReturn(List.of());

        PayrollReport report = service.payrollReport(
                new PayrollReportRequest(List.of(EMPLOYEE_ID), null, null, ANCHOR_DATE, ANCHOR_DATE),
                "admin"
        );

        assertThat(report.rows()).singleElement().satisfies(row -> {
            assertThat(row.status()).isEqualTo(PayrollDayStatus.PRESENT);
            assertThat(row.signInAtUtc()).isEqualTo(ist("09:00"));
            assertThat(row.signOutAtUtc()).isEqualTo(ist("23:00"));
            assertThat(row.lateSeconds()).isZero();
            assertThat(row.loginSeconds()).isEqualTo(12 * 3600);
            assertThat(row.netWorkSeconds()).isEqualTo(12 * 3600);
            assertThat(row.overtimeSeconds()).isEqualTo(4 * 3600);
            assertThat(row.flags()).doesNotContain("Late");
        });
        assertThat(report.totals().get(0).presentDays()).isEqualTo(1);
        assertThat(report.totals().get(0).netWorkSeconds()).isEqualTo(12 * 3600);
    }

    @Test
    void reportRangeAndEmployeeCapsAreRejected() {
        assertThatThrownBy(() -> service.payrollReport(
                new PayrollReportRequest(
                        List.of(EMPLOYEE_ID), null, null,
                        LocalDate.parse("2026-01-01"), LocalDate.parse("2026-04-10")),
                "admin"))
                .isInstanceOf(ReportRangeException.class)
                .hasMessageContaining("92");

        List<Long> tooManyEmployees = java.util.stream.LongStream.rangeClosed(1, 201).boxed().toList();
        assertThatThrownBy(() -> service.payrollReport(
                new PayrollReportRequest(tooManyEmployees, null, null, ANCHOR_DATE, ANCHOR_DATE),
                "admin"))
                .isInstanceOf(ReportRangeException.class)
                .hasMessageContaining("200");
    }

    @Test
    void unknownEmployeeOnThePerformanceReportIsNotFound() {
        when(employeeAccountRepository.findById(99L)).thenReturn(Optional.empty());

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        service.performanceReport(99L, ANCHOR_DATE, ANCHOR_DATE))
                .isInstanceOf(com.likers.ams.employee.EmployeeNotFoundException.class);
    }

    private EmployeeAccount employee() {
        EmployeeAccount employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        employee.setEmployeeCode("EMP-42");
        employee.setFirstName("Ada");
        employee.setLastName("Lovelace");
        employee.setRole(com.likers.ams.auth.EmployeeRole.EMPLOYEE);
        return employee;
    }

    private ScheduleResponse fixedSchedule() {
        return new ScheduleResponse(
                17L, "Fixed 9-18", ScheduleType.FIXED,
                java.time.LocalTime.of(9, 0), java.time.LocalTime.of(18, 0),
                null, null, null, 10, null,
                List.of(1, 2, 3, 4, 5, 6, 7), true,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private ScheduleResponse flexibleSchedule() {
        return new ScheduleResponse(
                18L, "Flexible", ScheduleType.FLEXIBLE_DAILY,
                null, null, 480, null, null, null, null,
                List.of(1, 2, 3, 4, 5, 6, 7), true,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private AttendanceBreak breakRecord(
            AttendanceSession session, LocalDateTime start, LocalDateTime end) {
        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setAttendanceSession(session);
        attendanceBreak.setStartedAtUtc(start);
        attendanceBreak.setEndedAtUtc(end);
        return attendanceBreak;
    }

    private LocalDateTime ist(String time) {
        return LocalDate.of(2026, 12, 2).atTime(java.time.LocalTime.parse(time))
                .atZone(java.time.ZoneId.of("Asia/Kolkata"))
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }

    private AttendanceSession session(Long id, EmployeeAccount employee, LocalDate workday) {
        AttendanceSession session = new AttendanceSession();
        session.setId(id);
        session.setEmployee(employee);
        session.setWorkday(workday);
        return session;
    }

    private AttendanceResponse response(
            Long id, Long employeeId, LocalDate workday, long workedSeconds, long breakSeconds
    ) {
        return new AttendanceResponse(
                id,
                employeeId,
                workday,
                LocalDateTime.of(workday, java.time.LocalTime.of(9, 0)),
                LocalDateTime.of(workday, java.time.LocalTime.of(17, 0)),
                "Asia/Kolkata",
                AttendanceState.COMPLETED,
                workedSeconds,
                breakSeconds,
                List.of(),
                AttendanceDayType.WORKING_DAY,
                null, null, null, null, 0, false, false, null
        );
    }
}
        