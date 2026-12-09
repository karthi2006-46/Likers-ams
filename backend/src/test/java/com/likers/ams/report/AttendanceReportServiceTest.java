package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceResponse;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.attendance.AttendanceState;
import com.likers.ams.auth.EmployeeAccount;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceReportServiceTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final LocalDate ANCHOR_DATE = LocalDate.parse("2026-12-02");

    @Mock
    private AttendanceSessionRepository attendanceSessionRepository;
    @Mock
    private AttendanceManagementService attendanceManagementService;

    private AttendanceReportService service;

    @BeforeEach
    void setUp() {
        service = new AttendanceReportService(
                attendanceSessionRepository,
                attendanceManagementService,
                Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC)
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
                List.of()
        );
    }
}
        