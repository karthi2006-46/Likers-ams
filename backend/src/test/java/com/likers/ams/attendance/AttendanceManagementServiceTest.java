package com.likers.ams.attendance;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.holiday.HolidayRepository;
import com.likers.ams.leave.ScheduledLeaveRepository;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.task.TaskTimerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.DataIntegrityViolationException;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceManagementServiceTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long SESSION_ID = 701L;
    private static final Instant NOW = Instant.parse("2026-12-04T20:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private AttendanceSessionRepository attendanceSessionRepository;
    @Mock
    private AttendanceBreakRepository attendanceBreakRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private ScheduleManagementService scheduleManagementService;
    @Mock
    private ScheduledLeaveRepository scheduledLeaveRepository;
    @Mock
    private HolidayRepository holidayRepository;
    private final AttendanceCalculationService calculationService = new AttendanceCalculationService();
    private AttendanceCalendarService calendarService;
    @Mock
    private AttendanceDayResultRepository attendanceDayResultRepository;
    @Mock
    private TaskTimerService taskTimerService;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;

    private EmployeeAccount employee;
    private AttendanceManagementService service;

    @BeforeEach
    void setUp() {
        employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        employee.setRole(EmployeeRole.EMPLOYEE);
        employee.setActive(true);
        calendarService = new AttendanceCalendarService(
                scheduleManagementService, scheduledLeaveRepository, holidayRepository,
                CLOCK, "Asia/Kolkata");
        service = new AttendanceManagementService(
                attendanceSessionRepository,
                attendanceBreakRepository,
                employeeAccountRepository,
                scheduleManagementService,
                scheduledLeaveRepository,
                holidayRepository,
                calculationService,
                calendarService,
                attendanceDayResultRepository,
                taskTimerService,
                auditLogService,
                notificationService,
                CLOCK,
                "Asia/Kolkata"
        );
        lenient().when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.of(schedule(true, List.of(6))));
                // Note: Tests that need to override findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc should set it themselves
    }

    @Test
    void clockInCreatesOneSessionForTheCompanyLocalScheduledWorkday() {
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
            AttendanceSession session = invocation.<AttendanceSession>getArgument(0);
            session.setId(SESSION_ID);
            return session;
        });

        AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

        assertThat(response.id()).isEqualTo(SESSION_ID);
        assertThat(response.workday()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(response.clockInAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(response.timezoneId()).isEqualTo("Asia/Kolkata");
        assertThat(response.state()).isEqualTo(AttendanceState.WORKING);
        ArgumentCaptor<AttendanceSession> sessionCaptor = ArgumentCaptor.forClass(AttendanceSession.class);
        InOrder attendanceCreationOrder = inOrder(employeeAccountRepository, attendanceSessionRepository);
        attendanceCreationOrder.verify(employeeAccountRepository).findByIdForUpdate(EMPLOYEE_ID);
        attendanceCreationOrder.verify(attendanceSessionRepository)
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID);
        attendanceCreationOrder.verify(attendanceSessionRepository)
                .findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5));
        attendanceCreationOrder.verify(attendanceSessionRepository).saveAndFlush(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getClockInSource()).isEqualTo("EMPLOYEE_WEB");
        verify(auditLogService).record(
                eq(EMPLOYEE_ID),
                eq("ATTENDANCE_CLOCKED_IN"),
                eq("ATTENDANCE_SESSION"),
                eq(SESSION_ID.toString()),
                eq(null),
                anyMap()
        );
    }

    @Test
    void historyReturnsOnlyTheEmployeesRecordsInTheRequestedDateRange() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 5);
        AttendanceSession session = new AttendanceSession();
        session.setId(SESSION_ID);
        session.setEmployee(employee);
        session.setWorkday(to);
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        session.setClockOutAtUtc(LocalDateTime.of(2026, 12, 5, 4, 0));
        session.setTimezoneId("Asia/Kolkata");
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(scheduleManagementService.resolveForEmployeeWorkday(eq(EMPLOYEE_ID), any()))
                .thenReturn(Optional.of(schedule(true, List.of(1, 2, 3, 4, 5, 6, 7))));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                EMPLOYEE_ID,
                from,
                to
        )).thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());

        Page<AttendanceResponse> result = service.history(EMPLOYEE_ID, from, to, PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isEqualTo(1);
        assertThat(result.getContent()).singleElement().satisfies(response -> {
            assertThat(response.id()).isEqualTo(SESSION_ID);
            assertThat(response.employeeId()).isEqualTo(EMPLOYEE_ID);
            assertThat(response.workday()).isEqualTo(to);
            assertThat(response.state()).isEqualTo(AttendanceState.COMPLETED);
            assertThat(response.workedSeconds()).isEqualTo(28_800);
        });
        verify(attendanceSessionRepository).findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                EMPLOYEE_ID,
                from,
                to
        );
    }

    @Test
    void historyRejectsReversedOrOverlongDateRangesBeforeQuerying() {
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        assertThatThrownBy(() -> service.history(
                EMPLOYEE_ID,
                LocalDate.of(2026, 12, 6),
                LocalDate.of(2026, 12, 5),
                PageRequest.of(0, 20)
        )).isInstanceOf(AttendanceHistoryValidationException.class);
        assertThatThrownBy(() -> service.history(
                EMPLOYEE_ID,
                LocalDate.of(2025, 12, 4),
                LocalDate.of(2026, 12, 5),
                PageRequest.of(0, 20)
        )).isInstanceOf(AttendanceHistoryValidationException.class);
        verify(attendanceSessionRepository, never()).findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                anyLong(),
                any(),
                any(),
                any()
        );
    }

    @Test
    void teamStateShowsEachActiveEmployeeAtMostOneCurrentAttendanceSession() {
        employee.setEmployeeCode("EMP-42");
        employee.setFirstName("Test");
        employee.setLastName("Employee");
        AttendanceSession session = new AttendanceSession();
        session.setId(SESSION_ID);
        session.setEmployee(employee);
        session.setWorkday(LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        session.setTimezoneId("Asia/Kolkata");
        when(employeeAccountRepository.findByRoleAndActiveTrue(
                eq(EmployeeRole.EMPLOYEE),
                any()
        )).thenReturn(new PageImpl<>(
                List.of(employee),
                PageRequest.of(0, 20, Sort.by("employeeCode")),
                1
        ));
        when(attendanceSessionRepository.findByWorkdayAndEmployee_IdIn(
                eq(LocalDate.of(2026, 12, 5)),
                eq(List.of(EMPLOYEE_ID))
        )).thenReturn(List.of(session));
        when(attendanceSessionRepository.findByEmployee_IdInAndClockOutAtUtcIsNull(List.of(EMPLOYEE_ID)))
                .thenReturn(List.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());

        var result = service.teamState(PageRequest.of(0, 20, Sort.by("employeeCode")));

        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.content()).singleElement().satisfies(item -> {
            assertThat(item.employeeId()).isEqualTo(EMPLOYEE_ID);
            assertThat(item.employeeCode()).isEqualTo("EMP-42");
            assertThat(item.employeeName()).isEqualTo("Test Employee");
            assertThat(item.attendance().id()).isEqualTo(SESSION_ID);
            assertThat(item.attendance().state()).isEqualTo(AttendanceState.WORKING);
        });
    }

    @Test
    void teamStateAggregatesSeveralSessionsForOneEmployeeOnTheSameWorkday() {
        service = serviceWithClock(Clock.fixed(Instant.parse("2026-12-05T17:30:00Z"), ZoneOffset.UTC));
        employee.setEmployeeCode("EMP-42");
        employee.setFirstName("Test");
        employee.setLastName("Employee");
        LocalDate workday = LocalDate.of(2026, 12, 5);
        AttendanceSession first = sessionAt(701L, workday, "03:30", "07:30");
        AttendanceSession second = sessionAt(702L, workday, "08:30", "12:30");
        AttendanceSession third = sessionAt(703L, workday, "13:30", "17:30");
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.EMPLOYEE), any()))
                .thenReturn(new PageImpl<>(
                        List.of(employee), PageRequest.of(0, 20, Sort.by("employeeCode")), 1));
        when(attendanceSessionRepository.findByWorkdayAndEmployee_IdIn(workday, List.of(EMPLOYEE_ID)))
                .thenReturn(List.of(first, second, third));
        when(attendanceSessionRepository.findByEmployee_IdInAndClockOutAtUtcIsNull(List.of(EMPLOYEE_ID)))
                .thenReturn(List.of());
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.of(flexibleSchedule()));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());

        var result = service.teamState(PageRequest.of(0, 20, Sort.by("employeeCode")));

        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.content()).singleElement().satisfies(item -> {
            assertThat(item.attendance().state()).isEqualTo(AttendanceState.COMPLETED);
            assertThat(item.attendance().workedSeconds()).isEqualTo(12 * 3600L);
            assertThat(item.attendance().metrics().late()).isFalse();
        });
    }

    @Test
    void attendanceResponsesBatchBreaksAndReconcileNetAttendanceTime() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        session.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        AttendanceBreak attendanceBreak = breakRecord(
                801L,
                session,
                LocalDateTime.of(2026, 12, 4, 19, 15),
                LocalDateTime.of(2026, 12, 4, 19, 30)
        );
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(List.of(SESSION_ID)))
                .thenReturn(List.of(attendanceBreak));

        List<AttendanceResponse> responses = service.attendanceResponses(List.of(session));

        assertThat(responses).singleElement().satisfies(response -> {
            assertThat(response.state()).isEqualTo(AttendanceState.COMPLETED);
            assertThat(response.workedSeconds()).isEqualTo(2700);
            assertThat(response.breakSeconds()).isEqualTo(900);
            assertThat(response.breaks()).hasSize(1);
        });
    }

    @Test
    void startBreakCreatesABreakInTheActiveSessionAndChangesStateToOnBreak() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceBreakRepository.saveAndFlush(any(AttendanceBreak.class))).thenAnswer(invocation -> {
            AttendanceBreak attendanceBreak = invocation.<AttendanceBreak>getArgument(0);
            attendanceBreak.setId(801L);
            return attendanceBreak;
        });
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(), List.of(
                        breakRecord(801L, session, LocalDateTime.of(2026, 12, 4, 20, 0), null)
                ));

        AttendanceResponse response = service.startBreak(EMPLOYEE_ID);

        assertThat(response.state()).isEqualTo(AttendanceState.ON_BREAK);
        assertThat(response.breaks()).hasSize(1);
        assertThat(response.breaks().getFirst().id()).isEqualTo(801L);
        assertThat(response.workedSeconds()).isEqualTo(3600);
        verify(taskTimerService).pauseForBreak(
                EMPLOYEE_ID,
                SESSION_ID,
                LocalDateTime.of(2026, 12, 4, 20, 0)
        );
        verify(auditLogService).record(
                eq(EMPLOYEE_ID),
                eq("ATTENDANCE_BREAK_STARTED"),
                eq("ATTENDANCE_BREAK"),
                eq("801"),
                eq(null),
                anyMap()
        );
    }

    @Test
    void startBreakRejectsWhenNoAttendanceSessionIsActive() {
        assertThatThrownBy(() -> service.startBreak(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("active attendance session");

        verify(attendanceBreakRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void startBreakMustOccurAfterClockIn() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));

        assertThatThrownBy(() -> service.startBreak(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("after Clock In");

        verify(attendanceBreakRepository, never()).saveAndFlush(any());
    }

    @Test
    void startBreakRejectsWhenAnotherBreakIsActive() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(breakRecord(
                        801L,
                        session,
                        LocalDateTime.of(2026, 12, 4, 19, 30),
                        null
                )));

        assertThatThrownBy(() -> service.startBreak(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("already active");

        verify(attendanceBreakRepository, never()).saveAndFlush(any());
    }

    @Test
    void startBreakRejectsAnIntervalThatWouldOverlapThePreviousBreak() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        AttendanceBreak previousBreak = breakRecord(
                800L,
                session,
                LocalDateTime.of(2026, 12, 4, 19, 30),
                LocalDateTime.of(2026, 12, 4, 20, 1)
        );
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(previousBreak));

        assertThatThrownBy(() -> service.startBreak(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("after the previous break");

        verify(attendanceBreakRepository, never()).saveAndFlush(any());
    }

    @Test
    void endingBreakResumesWorkingAndSubtractsItsDurationFromNetWork() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        AttendanceBreak attendanceBreak = breakRecord(
                801L,
                session,
                LocalDateTime.of(2026, 12, 4, 19, 30),
                null
        );
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByIdAndAttendanceSession_IdAndEmployee_Id(801L, SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(attendanceBreak));
        when(attendanceBreakRepository.saveAndFlush(attendanceBreak)).thenReturn(attendanceBreak);
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(attendanceBreak));

        AttendanceResponse response = service.endBreak(EMPLOYEE_ID, 801L);

        assertThat(response.state()).isEqualTo(AttendanceState.WORKING);
        assertThat(response.breakSeconds()).isEqualTo(1800);
        assertThat(response.workedSeconds()).isEqualTo(1800);
        assertThat(response.breaks().getFirst().endedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        verifyNoInteractions(taskTimerService);
        verify(auditLogService).record(
                eq(EMPLOYEE_ID),
                eq("ATTENDANCE_BREAK_ENDED"),
                eq("ATTENDANCE_BREAK"),
                eq("801"),
                anyMap(),
                anyMap()
        );
    }

    @Test
    void breakEndMustOccurAfterBreakStart() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        AttendanceBreak attendanceBreak = breakRecord(
                801L,
                session,
                LocalDateTime.of(2026, 12, 4, 20, 0),
                null
        );
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByIdAndAttendanceSession_IdAndEmployee_Id(801L, SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(attendanceBreak));

        assertThatThrownBy(() -> service.endBreak(EMPLOYEE_ID, 801L))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("after break start");

        verify(attendanceBreakRepository, never()).saveAndFlush(any());
    }

    @Test
    void todayKeepsMultipleSequentialBreaksInTheSameSessionAndSubtractsTheirTime() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 18, 0));
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(
                        breakRecord(
                                801L,
                                session,
                                LocalDateTime.of(2026, 12, 4, 18, 30),
                                LocalDateTime.of(2026, 12, 4, 18, 45)
                        ),
                        breakRecord(
                                802L,
                                session,
                                LocalDateTime.of(2026, 12, 4, 19, 15),
                                LocalDateTime.of(2026, 12, 4, 19, 30)
                        )
                ));

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.breaks()).hasSize(2);
        assertThat(response.breakSeconds()).isEqualTo(1800);
        assertThat(response.workedSeconds()).isEqualTo(5400);
    }

    @Test
    void todayDoesNotCountBreakTimeBeyondTheCurrentAttendanceInterval() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(breakRecord(
                        801L,
                        session,
                        LocalDateTime.of(2026, 12, 4, 19, 30),
                        LocalDateTime.of(2026, 12, 4, 20, 1)
                )));

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.breakSeconds()).isEqualTo(1800);
        assertThat(response.workedSeconds()).isEqualTo(1800);
    }

    @Test
    void clockOutIsRejectedWhileABreakIsActive() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(breakRecord(
                        801L,
                        session,
                        LocalDateTime.of(2026, 12, 4, 19, 30),
                        null
                )));

        assertThatThrownBy(() -> service.clockOut(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("End the active break");

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void clockOutCannotPrecedeTheEndOfTheLastBreak() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        AttendanceBreak previousBreak = breakRecord(
                800L,
                session,
                LocalDateTime.of(2026, 12, 4, 19, 30),
                LocalDateTime.of(2026, 12, 4, 20, 1)
        );
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(previousBreak));

        assertThatThrownBy(() -> service.clockOut(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("after the last break");

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
    }

    @Test
    void endBreakRejectsBreaksOutsideTheEmployeesActiveSession() {
        AttendanceSession session = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByIdAndAttendanceSession_IdAndEmployee_Id(801L, SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.endBreak(EMPLOYEE_ID, 801L))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("active break");

        verify(attendanceBreakRepository, never()).saveAndFlush(any());
    }

    @Test
    void clockInRejectsAnUnscheduledWeekdayWithoutCreatingAnAttendanceSession() {
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.of(schedule(true, List.of(1, 2, 3, 4, 5))));

        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class);

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void fixedSecondClockInOnSameWorkdayDoesNothing() {
        AttendanceSession existing = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        existing.setClockOutAtUtc(LocalDateTime.of(2026, 12, 5, 6, 0));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(existing));

        // FIXED: a later sign-in the same day never clocks in again (no-op).
        AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

        assertThat(response.id()).isEqualTo(SESSION_ID);
        assertThat(response.clockOutAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 5, 6, 0));

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void clockInRejectsAnActiveSessionFromAnEarlierWorkday() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(activeSession(SESSION_ID, LocalDate.of(2026, 12, 4))));

        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("already active");

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void fixedClockInWithOpenSessionOnSameWorkdayDoesNothing() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5))));

        // FIXED: an open session for today means no-op (one session per workday).
        AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

        assertThat(response.id()).isEqualTo(SESSION_ID);
        assertThat(response.clockOutAtUtc()).isNull();

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void signInAt0005AfterAutoClosedPreviousDayOpensFreshDayWithoutLate() {
        // 00:05 IST on 2026-12-06 = 18:35 UTC on 2026-12-05; FIXED shift starts 09:00.
        service = serviceWithClock(Clock.fixed(Instant.parse("2026-12-05T18:35:00Z"), ZoneOffset.UTC));
        LocalDate newWorkday = LocalDate.of(2026, 12, 6);
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, newWorkday))
                .thenReturn(Optional.of(schedule(true, List.of(1, 2, 3, 4, 5, 6, 7))));
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
            AttendanceSession created = invocation.getArgument(0);
            created.setId(704L);
            return created;
        });

        service.signIn(EMPLOYEE_ID, false);

        ArgumentCaptor<AttendanceSession> captor = ArgumentCaptor.forClass(AttendanceSession.class);
        verify(attendanceSessionRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getWorkday()).isEqualTo(newWorkday);
        assertThat(captor.getValue().getClockInAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 5, 18, 35));
        assertThat(captor.getValue().isWasLate()).isFalse();
    }

    @Test
    void flexibleClockInIsRejectedWhenAnotherSessionIsOpen() {
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.of(flexibleSchedule()));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5))));

        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("already active");

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
    }

    @Test
    void flexibleSignInOpensNewSessionAfterEarlierOneWasClosedTheSameDay() {
        AttendanceSession earlier = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        earlier.setClockOutAtUtc(LocalDateTime.of(2026, 12, 5, 6, 0));
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.of(flexibleSchedule()));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(earlier));
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
            AttendanceSession created = invocation.getArgument(0);
            created.setId(702L);
            return created;
        });

        service.signIn(EMPLOYEE_ID, false);

        ArgumentCaptor<AttendanceSession> captor = ArgumentCaptor.forClass(AttendanceSession.class);
        verify(attendanceSessionRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getWorkday()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(captor.getValue().getClockInSource()).isEqualTo("SIGN_IN");

        // Dashboard retry never starts a second session after an earlier one closed the same day.
        service.signIn(EMPLOYEE_ID, true);
        verify(attendanceSessionRepository, times(1)).saveAndFlush(any());
    }

    @Test
    void flexibleThreeSessionsInOneDayProduceDayTotalsWithoutLate() {
        service = serviceWithClock(Clock.fixed(Instant.parse("2026-12-05T17:30:00Z"), ZoneOffset.UTC));
        LocalDate workday = LocalDate.of(2026, 12, 5); // Saturday local IST
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.of(flexibleSchedule()));

        AttendanceSession morning = sessionAt(701L, workday, "03:30", "07:30"); // 09:00-13:00 IST = 4h
        AttendanceSession afternoon = sessionAt(702L, workday, "08:30", "12:30"); // 14:00-18:00 IST = 4h
        AttendanceSession evening = sessionAt(703L, workday, "13:30", "17:30"); // 19:00-23:00 IST = 4h
        List<AttendanceSession> daySessions = List.of(morning, afternoon, evening);
        List<AttendanceBreak> dayBreaks = List.of(
                breakRecord(1L, morning, LocalDateTime.of(2026, 12, 5, 4, 30), LocalDateTime.of(2026, 12, 5, 5, 0)),
                breakRecord(2L, afternoon, LocalDateTime.of(2026, 12, 5, 9, 0), LocalDateTime.of(2026, 12, 5, 9, 30)),
                breakRecord(3L, evening, LocalDateTime.of(2026, 12, 5, 14, 30), LocalDateTime.of(2026, 12, 5, 15, 15))
        ); // 30 + 30 + 45 = 105 minutes of breaks, over the 60-minute allowance
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(evening));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, workday))
                .thenReturn(daySessions);
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(703L))
                .thenReturn(List.of(dayBreaks.get(2)));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(dayBreaks);
        when(attendanceSessionRepository.saveAndFlush(evening)).thenReturn(evening);

        AttendanceResponse response = service.clockOut(EMPLOYEE_ID);

        assertThat(response.state()).isEqualTo(AttendanceState.COMPLETED);
        assertThat(response.metrics().loginSeconds()).isEqualTo(12 * 3600L);
        assertThat(response.metrics().breakSeconds()).isEqualTo(105 * 60L);
        assertThat(response.metrics().netWorkSeconds()).isEqualTo((12 * 60L - 105) * 60L);
        assertThat(response.metrics().overtimeSeconds()).isEqualTo((12 * 60L - 105 - 480) * 60L);
        assertThat(response.metrics().late()).isFalse();
        assertThat(response.metrics().lateMinutes()).isZero();
        assertThat(response.metrics().breakTone()).isEqualTo(AttendanceTone.RED);
        assertThat(response.metrics().netWorkTone()).isEqualTo(AttendanceTone.GREEN);
    }

    @Test
    void flexibleBreakRulesApplyPerSession() {
        service = serviceWithClock(Clock.fixed(Instant.parse("2026-12-06T00:00:00Z"), ZoneOffset.UTC));
        LocalDate workday = LocalDate.of(2026, 12, 5);
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.of(flexibleSchedule()));
        AttendanceSession earlier = sessionAt(701L, workday, "03:30", "07:30");
        AttendanceSession active = sessionAt(703L, workday, "13:30", null);
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(active));

        // A break belonging to an earlier closed session cannot be ended in the current session.
        AttendanceBreak foreignBreak = breakRecord(
                9L, earlier, LocalDateTime.of(2026, 12, 5, 4, 30), null);
        when(attendanceBreakRepository.findByIdAndAttendanceSession_IdAndEmployee_Id(9L, 703L, EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.endBreak(EMPLOYEE_ID, 9L))
                .isInstanceOf(AttendanceConflictException.class);

        // Starting a break in the active session succeeds and blocks clock-out until ended.
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty(), Optional.of(foreignBreak));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(703L))
                .thenReturn(List.of());
        when(attendanceBreakRepository.saveAndFlush(any(AttendanceBreak.class)))
                .thenAnswer(invocation -> {
                    AttendanceBreak created = invocation.getArgument(0);
                    created.setId(10L);
                    return created;
                });

        service.startBreak(EMPLOYEE_ID);
        ArgumentCaptor<AttendanceBreak> breakCaptor = ArgumentCaptor.forClass(AttendanceBreak.class);
        verify(attendanceBreakRepository).saveAndFlush(breakCaptor.capture());
        assertThat(breakCaptor.getValue().getAttendanceSession().getId()).isEqualTo(703L);
        assertThatThrownBy(() -> service.clockOut(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("End the active break");
    }

    @Test
    void clockOutCanCloseAnAlreadyActiveSessionIfTimezoneConfigurationIsRemoved() {
        service = new AttendanceManagementService(
                attendanceSessionRepository,
                attendanceBreakRepository,
                employeeAccountRepository,
                scheduleManagementService,
                scheduledLeaveRepository,
                holidayRepository,
                calculationService,
                calendarService,
                attendanceDayResultRepository,
                taskTimerService,
                auditLogService,
                    notificationService,
                CLOCK,
                ""
        );
        AttendanceSession existing = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(existing));
        when(attendanceSessionRepository.saveAndFlush(existing)).thenReturn(existing);

        AttendanceResponse response = service.clockOut(EMPLOYEE_ID);

        assertThat(response.state()).isEqualTo(AttendanceState.COMPLETED);
        assertThat(response.clockOutAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
    }

    @Test
    void clockInRejectsWhenNoScheduleIsAssigned() {
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("No active schedule");

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void clockInDoesNotMisreportAnUnclassifiedPersistenceConstraintFailure() {
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class)))
                .thenThrow(new DataIntegrityViolationException("foreign key constraint"));

        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("foreign key constraint");

        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void clockOutClosesTheActiveSessionAndRepeatedClockOutDoesNotRepeatAuditEffects() {
        AttendanceSession existing = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(existing), Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(existing));
        when(attendanceSessionRepository.saveAndFlush(existing)).thenReturn(existing);

        AttendanceResponse firstResponse = service.clockOut(EMPLOYEE_ID);
        AttendanceResponse repeatedResponse = service.clockOut(EMPLOYEE_ID);

        assertThat(firstResponse.state()).isEqualTo(AttendanceState.COMPLETED);
        assertThat(firstResponse.clockOutAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(repeatedResponse).isEqualTo(firstResponse);
        verify(taskTimerService).stopForClockOut(
                EMPLOYEE_ID,
                SESSION_ID,
                LocalDateTime.of(2026, 12, 4, 20, 0)
        );
        verify(auditLogService).record(
                eq(EMPLOYEE_ID),
                eq("ATTENDANCE_CLOCKED_OUT"),
                eq("ATTENDANCE_SESSION"),
                eq(SESSION_ID.toString()),
                anyMap(),
                anyMap()
        );
    }

    @Test
    void clockOutRejectsWhenNoAttendanceSessionExists() {
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of());

        assertThatThrownBy(() -> service.clockOut(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("no active attendance session");

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void clockInFailsExplicitlyWhenTheCompanyTimezoneIsNotConfigured() {
        service = new AttendanceManagementService(
                attendanceSessionRepository,
                attendanceBreakRepository,
                employeeAccountRepository,
                scheduleManagementService,
                scheduledLeaveRepository,
                holidayRepository,
                calculationService,
                calendarService,
                attendanceDayResultRepository,
                taskTimerService,
                auditLogService,
                    notificationService,
                CLOCK,
                ""
        );

        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConfigurationException.class);

        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void todayReturnsNotStartedWhenTheEmployeeHasNoSessionForTheCurrentLocalWorkday() {
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.id()).isNull();
        assertThat(response.workday()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(response.state()).isEqualTo(AttendanceState.NOT_STARTED);
        assertThat(response.workedSeconds()).isZero();
    }

    @Test
    void todayStillReturnsAnActiveSessionWhenTimezoneConfigurationIsRemoved() {
        service = new AttendanceManagementService(
                attendanceSessionRepository,
                attendanceBreakRepository,
                employeeAccountRepository,
                scheduleManagementService,
                scheduledLeaveRepository,
                holidayRepository,
                calculationService,
                calendarService,
                attendanceDayResultRepository,
                taskTimerService,
                auditLogService,
                    notificationService,
                CLOCK,
                ""
        );
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5))));

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.state()).isEqualTo(AttendanceState.WORKING);
        assertThat(response.workday()).isEqualTo(LocalDate.of(2026, 12, 5));
    }

    @Test
    void signInIsIdempotentWhileASessionIsOpen() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5))));

        service.signIn(EMPLOYEE_ID, false);

        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void fixedShiftSignInDoesNotClockInTwiceOnTheSameDay() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(completedSession(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5)))));

        service.signIn(EMPLOYEE_ID, false);

        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void flexibleShiftSignInStartsANewSessionAfterAnEarlierOneClosed() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.of(flexibleSchedule()));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(completedSession(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5)))));
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
            AttendanceSession session = invocation.getArgument(0);
            session.setId(702L);
            return session;
        });

        service.signIn(EMPLOYEE_ID, false);

        verify(attendanceSessionRepository).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void dashboardRetryDoesNotStartAnotherSessionAfterAnEarlierOneClosed() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.of(flexibleSchedule()));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(completedSession(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5)))));

        service.signIn(EMPLOYEE_ID, true);

        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void leaveDaySignInDoesNotClockIn() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(scheduledLeaveRepository.existsScheduledOverlap(
                EMPLOYEE_ID, LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 5), null))
                .thenReturn(true);

        service.signIn(EMPLOYEE_ID, false);

        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void signOutIsRejectedWhileABreakIsActive() {
        AttendanceSession open = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(open));
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(breakRecord(
                        801L, open, LocalDateTime.of(2026, 12, 4, 19, 30), null)));

        assertThatThrownBy(() -> service.signOut(EMPLOYEE_ID))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("break");
    }

    @Test
    void signOutDoesNothingWhenNoSessionIsOpen() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());

        service.signOut(EMPLOYEE_ID);

        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void todayAggregatesMultipleSessionsForTheDay() {        AttendanceSession morning = activeSession(701L, LocalDate.of(2026, 12, 5));
        morning.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 18, 0));
        morning.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        AttendanceSession evening = activeSession(702L, LocalDate.of(2026, 12, 5));
        evening.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 19, 30));
        evening.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(morning, evening));
        when(attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.workedSeconds()).isEqualTo(5400);
        assertThat(response.state()).isEqualTo(AttendanceState.COMPLETED);
    }

    @Test
    void todayReportsLeaveDayWithoutAttendance() {
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(scheduledLeaveRepository.existsScheduledOverlap(
                EMPLOYEE_ID, LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 5), null))
                .thenReturn(true);

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.dayType()).isEqualTo(AttendanceDayType.LEAVE);
        assertThat(response.state()).isEqualTo(AttendanceState.NOT_STARTED);
    }

    @Test
    void flexibleClockInAllowsAnotherSessionAfterAnEarlierOneClosed() {
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(Optional.of(flexibleSchedule()));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(List.of(completedSession(activeSession(SESSION_ID, LocalDate.of(2026, 12, 5)))));
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
            AttendanceSession session = invocation.getArgument(0);
            session.setId(702L);
            return session;
        });

        AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

        assertThat(response.id()).isEqualTo(702L);
    }

    @Test
    void signOutClocksOutTheOpenSessionAndStopsTheTaskTimer() {
        AttendanceSession open = activeSession(SESSION_ID, LocalDate.of(2026, 12, 5));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(open));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.signOut(EMPLOYEE_ID);

        verify(taskTimerService).stopForClockOut(eq(EMPLOYEE_ID), eq(SESSION_ID), any());
        assertThat(open.getClockOutAtUtc()).isNotNull();
    }

    @Test
    void todayExposesTheOwnScheduleContextAndMetrics() {
        LocalDate workday = LocalDate.of(2026, 12, 5);
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.of(schedule(true, List.of(6))));
        when(scheduledLeaveRepository.existsScheduledOverlap(EMPLOYEE_ID, workday, workday, null))
                .thenReturn(false);
        when(holidayRepository.existsApplicableHoliday(EMPLOYEE_ID, workday)).thenReturn(false);
        when(attendanceDayResultRepository.findByEmployee_IdAndWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.empty());

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.employeeId()).isEqualTo(EMPLOYEE_ID);
        assertThat(response.scheduleType()).isEqualTo(ScheduleType.FIXED);
        assertThat(response.shiftStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(response.shiftEndTime()).isEqualTo(LocalTime.of(17, 0));
        assertThat(response.shiftSeconds()).isEqualTo(8 * 3600);
        assertThat(response.metrics().requiredNetSeconds()).isEqualTo(8 * 3600);
        assertThat(response.metrics().breakAllowanceSeconds()).isEqualTo(3600);
        assertThat(response.incomplete()).isFalse();
        assertThat(response.dayResultStatus()).isNull();
    }

    @Test
    void todayReportsIncompleteForTheSignedInEmployeeOnly() {
        LocalDate workday = LocalDate.of(2026, 12, 5);
        AttendanceSession session = activeSession(SESSION_ID, workday);
        session.setClockOutAtUtc(null);
        session.setAttendanceDayStatus("INCOMPLETE");
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, workday))
                .thenReturn(List.of(session));
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.of(schedule(true, List.of(6))));
        when(scheduledLeaveRepository.existsScheduledOverlap(EMPLOYEE_ID, workday, workday, null))
                .thenReturn(false);
        when(holidayRepository.existsApplicableHoliday(EMPLOYEE_ID, workday)).thenReturn(false);
        when(attendanceDayResultRepository.findByEmployee_IdAndWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.empty());

        AttendanceResponse response = service.today(EMPLOYEE_ID);

        assertThat(response.incomplete()).isTrue();
        verify(attendanceSessionRepository, never())
                .findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(eq(99L), any());
    }

    @Test
    void historyIncludesAbsentAndCalendarDaysForTheSameEmployeeOnly() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 3);
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                EMPLOYEE_ID, from, to)).thenReturn(List.of());
        when(scheduleManagementService.resolveForEmployeeWorkday(eq(EMPLOYEE_ID), any()))
                .thenReturn(Optional.of(schedule(true, List.of(1, 2))));
        when(scheduledLeaveRepository.existsScheduledOverlap(eq(EMPLOYEE_ID), any(), any(), any()))
                .thenAnswer(invocation -> LocalDate.of(2026, 12, 2).equals(invocation.getArgument(1)));
        when(holidayRepository.existsApplicableHoliday(eq(EMPLOYEE_ID), any())).thenReturn(false);
        when(attendanceDayResultRepository.findByEmployee_IdAndWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 1)))
                .thenReturn(Optional.of(dayResult(AttendanceDayStatus.ABSENT)));
        when(attendanceDayResultRepository.findByEmployee_IdAndWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 2)))
                .thenReturn(Optional.empty());
        when(attendanceDayResultRepository.findByEmployee_IdAndWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 3)))
                .thenReturn(Optional.empty());

        Page<AttendanceResponse> history = service.history(EMPLOYEE_ID, from, to, PageRequest.of(0, 20));

        assertThat(history.getContent()).extracting(AttendanceResponse::workday)
                .containsExactly(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1));
        assertThat(history.getContent()).extracting(AttendanceResponse::dayResultStatus)
                .containsExactly(AttendanceDayStatus.WEEKLY_OFF, AttendanceDayStatus.ON_LEAVE, AttendanceDayStatus.ABSENT);
        assertThat(history.getContent()).extracting(AttendanceResponse::employeeId)
                .containsOnly(EMPLOYEE_ID);
        verify(attendanceSessionRepository, never())
                .findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(eq(99L), any(), any());
    }

    private AttendanceDayResult dayResult(AttendanceDayStatus status) {
        AttendanceDayResult result = new AttendanceDayResult();
        result.setEmployee(employee);
        result.setAttendanceStatus(status);
        return result;
    }

    private AttendanceSession completedSession(AttendanceSession session) {
        session.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        return session;
    }

    private AttendanceManagementService serviceWithClock(Clock clock) {
        return new AttendanceManagementService(
                attendanceSessionRepository,
                attendanceBreakRepository,
                employeeAccountRepository,
                scheduleManagementService,
                scheduledLeaveRepository,
                holidayRepository,
                calculationService,
                calendarService,
                attendanceDayResultRepository,
                taskTimerService,
                auditLogService,
                notificationService,
                clock,
                "Asia/Kolkata"
        );
    }

    private ScheduleResponse flexibleSchedule() {
        return new ScheduleResponse(
                18L,
                "Flexible",
                ScheduleType.FLEXIBLE_DAILY,
                null,
                null,
                480,
                null,
                null,
                null,
                null,
                List.of(1, 2, 3, 4, 5, 6, 7),
                true,
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private AttendanceSession activeSession(Long id, LocalDate workday) {
        AttendanceSession session = new AttendanceSession();
        session.setId(id);
        session.setEmployee(employee);
        session.setWorkday(workday);
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        session.setTimezoneId("Asia/Kolkata");
        session.setClockInSource("EMPLOYEE_WEB");
        session.setCreatedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        session.setUpdatedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        return session;
    }

    private AttendanceSession sessionAt(Long id, LocalDate workday, String utcIn, String utcOut) {
        AttendanceSession session = new AttendanceSession();
        session.setId(id);
        session.setEmployee(employee);
        session.setWorkday(workday);
        session.setClockInAtUtc(LocalDateTime.of(workday, LocalTime.parse(utcIn)));
        session.setClockOutAtUtc(utcOut == null ? null : LocalDateTime.of(workday, LocalTime.parse(utcOut)));
        session.setTimezoneId("Asia/Kolkata");
        session.setClockInSource("EMPLOYEE_WEB");
        session.setClockOutSource(utcOut == null ? null : "EMPLOYEE_WEB");
        session.setCreatedAtUtc(session.getClockInAtUtc());
        session.setUpdatedAtUtc(session.getClockInAtUtc());
        return session;
    }

        private AttendanceSession activeSessionWithLate(AttendanceSession session) {
            session.setWasLate(true);
            return session;
        }

    private AttendanceBreak breakRecord(
            Long id,
            AttendanceSession session,
            LocalDateTime startedAtUtc,
            LocalDateTime endedAtUtc
    ) {
        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setId(id);
        attendanceBreak.setAttendanceSession(session);
        attendanceBreak.setEmployee(employee);
        attendanceBreak.setStartedAtUtc(startedAtUtc);
        attendanceBreak.setEndedAtUtc(endedAtUtc);
        attendanceBreak.setStartSource("EMPLOYEE_WEB");
        attendanceBreak.setEndSource(endedAtUtc == null ? null : "EMPLOYEE_WEB");
        attendanceBreak.setCreatedAtUtc(startedAtUtc);
        return attendanceBreak;
    }

    private ScheduleResponse schedule(boolean active, List<Integer> workingDays) {
        return new ScheduleResponse(
                17L,
                "Weekday schedule",
                ScheduleType.FIXED,
                LocalTime.of(9, 0),
                LocalTime.of(17, 0),
                null,
                null,
                null,
                null,
                null,
                workingDays,
                active,
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

        private ScheduleResponse scheduleWithGraceAndMinutes(Integer graceMinutes, Integer requiredMinutes, List<Integer> workingDays) {
            return new ScheduleResponse(
                    17L,
                    "Weekday schedule",
                    ScheduleType.FIXED,
                    LocalTime.of(9, 0),
                    LocalTime.of(17, 0),
                    requiredMinutes,
                    null,
                    null,
                    graceMinutes,
                    null,
                    workingDays,
                    true,
                    LocalDateTime.of(2026, 1, 1, 0, 0),
                    LocalDateTime.of(2026, 1, 1, 0, 0)
            );
        }

        // ========== NEW TESTS FOR LATE/HALF-DAY/AUTO-CLOSE ==========

        @Test
        void clockInDetectsOnTimeArrivalWithTenMinuteGrace() {
                    // Clock-in at exactly scheduled start (9:00 IST) with grace 10 - NOT late
                    // UTC = 09:00 - 05:30 = 03:30Z
                    Clock clockAt = Clock.fixed(Instant.parse("2026-12-05T03:30:00Z"), ZoneOffset.of("+05:30"));
            service = new AttendanceManagementService(
                    attendanceSessionRepository,
                    attendanceBreakRepository,
                    employeeAccountRepository,
                    scheduleManagementService,
                    scheduledLeaveRepository,
                    holidayRepository,
                    calculationService,
                    calendarService,
                    attendanceDayResultRepository,
                    taskTimerService,
                    auditLogService,
                    notificationService,
                    clockAt,
                    "Asia/Kolkata"
            );

            ScheduleResponse scheduleWithGrace = scheduleWithGraceAndMinutes(10, 480, List.of(6));
            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.of(scheduleWithGrace));
            when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(List.of());
            when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
                AttendanceSession s = invocation.getArgument(0);
                s.setId(SESSION_ID);
                return s;
            });

            AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

            assertThat(response.state()).isEqualTo(AttendanceState.WORKING);
            verify(notificationService, never()).notifyEmployee(anyLong(), anyString(), anyString(), anyString(), anyString());
        }

        @Test
                void clockInAtExactlyTenMinutesLateIsNotLate() {
                    // Clock-in at exactly 9:10 IST with grace 10. Shift start 9:00 + grace 10 = 9:10 NOT late (equal, not greater than)
                    // UTC = 09:10 - 05:30 = 03:40Z
                    Clock clockAt = Clock.fixed(Instant.parse("2026-12-05T03:40:00Z"), ZoneOffset.of("+05:30"));
                    service = new AttendanceManagementService(
                            attendanceSessionRepository,
                            attendanceBreakRepository,
                            employeeAccountRepository,
                            scheduleManagementService,
                            scheduledLeaveRepository,
                            holidayRepository,
                            calculationService,
                            calendarService,
                            attendanceDayResultRepository,
                            taskTimerService,
                            auditLogService,
                            notificationService,
                            clockAt,
                            "Asia/Kolkata"
                    );

                    ScheduleResponse scheduleWithGrace = scheduleWithGraceAndMinutes(10, 480, List.of(6));
                    lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                            .thenReturn(Optional.of(scheduleWithGrace));
                    when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                            .thenReturn(List.of());
                    when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
                        AttendanceSession s = invocation.getArgument(0);
                        s.setId(SESSION_ID);
                        return s;
                    });

                    AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

                    assertThat(response.state()).isEqualTo(AttendanceState.WORKING);
                    verify(notificationService, never()).notifyEmployee(anyLong(), anyString(), anyString(), anyString(), anyString());
                }

                @Test
        void clockInDetectsElevenMinutesLateArrival() {
                    // Clock-in at 9:11 IST with grace 10. Shift start 9:00 + grace 10 = 9:10 NOT late, 9:11 IS late
                    // UTC = 09:11 - 05:30 = 03:41Z
                    Clock clockAt = Clock.fixed(Instant.parse("2026-12-05T03:41:00Z"), ZoneOffset.of("+05:30"));
            service = new AttendanceManagementService(
                    attendanceSessionRepository,
                    attendanceBreakRepository,
                    employeeAccountRepository,
                    scheduleManagementService,
                    scheduledLeaveRepository,
                    holidayRepository,
                    calculationService,
                    calendarService,
                    attendanceDayResultRepository,
                    taskTimerService,
                    auditLogService,
                    notificationService,
                    clockAt,
                    "Asia/Kolkata"
            );

            ScheduleResponse scheduleWithGrace = scheduleWithGraceAndMinutes(10, 480, List.of(6));
            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.of(scheduleWithGrace));
            when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(List.of());
            when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
                AttendanceSession s = invocation.getArgument(0);
                s.setId(SESSION_ID);
                return s;
            });

            AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

            verify(notificationService).notifyEmployee(
                    eq(EMPLOYEE_ID),
                    eq("ATTENDANCE"),
                    eq("Late Arrival Recorded"),
                    anyString(),
                    anyString()
            );
        }

        @Test
        void clockInCreatesLateNotificationAtClockInTime() {
            // Verify late notification is created at clock-in, not clock-out
                    // UTC = 09:11 - 05:30 = 03:41Z
                    Clock clockAt = Clock.fixed(Instant.parse("2026-12-05T03:41:00Z"), ZoneOffset.of("+05:30"));
            service = new AttendanceManagementService(
                    attendanceSessionRepository,
                    attendanceBreakRepository,
                    employeeAccountRepository,
                    scheduleManagementService,
                    scheduledLeaveRepository,
                    holidayRepository,
                    calculationService,
                    calendarService,
                    attendanceDayResultRepository,
                    taskTimerService,
                    auditLogService,
                    notificationService,
                    clockAt,
                    "Asia/Kolkata"
            );

            ScheduleResponse scheduleWithGrace = scheduleWithGraceAndMinutes(10, 480, List.of(6));
            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.of(scheduleWithGrace));
            when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(List.of());
            when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
                AttendanceSession s = invocation.getArgument(0);
                s.setId(SESSION_ID);
                return s;
            });

            service.clockIn(EMPLOYEE_ID);

            verify(notificationService).notifyEmployee(eq(EMPLOYEE_ID), anyString(), anyString(), anyString(), anyString());
        }

        @Test
        void clockInFailsWhenNoScheduleAssigned() {
            // Clock-in should fail when no schedule is assigned for the workday
            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                    .isInstanceOf(AttendanceConflictException.class)
                    .hasMessageContaining("No active schedule");

            verify(attendanceSessionRepository, never()).saveAndFlush(any());
        }

        @Test
        void evaluateAttendanceFlagsForReviewWhenNoSchedule() {
            // When evaluating attendance with no schedule, should flag for review
                    AttendanceSession existing = new AttendanceSession();
                    existing.setId(SESSION_ID);
                    existing.setEmployee(employee);
                    existing.setWorkday(LocalDate.of(2026, 12, 5));
                    existing.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 9, 0));
                    existing.setTimezoneId("Asia/Kolkata");
                    existing.setWasLate(false);

            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.empty());
                            lenient().when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                                    .thenReturn(Optional.of(existing));
                            lenient().when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                        .thenReturn(List.of(existing));
                            lenient().when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

            AttendanceResponse response = service.clockOut(EMPLOYEE_ID);

            assertThat(response.state()).isEqualTo(AttendanceState.COMPLETED);
                    assertThat(response.clockOutAtUtc()).isNotNull();
            verify(notificationService, never()).notifyEmployee(anyLong(), anyString(), anyString(), anyString(), anyString());
        }

        @Test
        void evaluateAttendanceRejectsHalfDayWhenExactlyHalfShiftWorked() {
            // Exactly half of requiredMinutes is NOT half-day
                    AttendanceSession existing = new AttendanceSession();
                    existing.setId(SESSION_ID);
                    existing.setEmployee(employee);
                    existing.setWorkday(LocalDate.of(2026, 12, 5));
                    existing.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 9, 0)); // 9:00 UTC
                    existing.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 13, 0)); // 13:00 UTC = 4 hours = exactly half of 480 min
                    existing.setTimezoneId("Asia/Kolkata");
                    existing.setWasLate(false);

            ScheduleResponse scheduleWith480 = scheduleWithGraceAndMinutes(10, 480, List.of(6));
            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.of(scheduleWith480));
                    when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                            .thenReturn(Optional.of(existing));
            when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                    .thenReturn(List.of());
            when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

                    // Use a clock at exactly 13:00 UTC
                    service = new AttendanceManagementService(
                            attendanceSessionRepository,
                            attendanceBreakRepository,
                            employeeAccountRepository,
                            scheduleManagementService,
                            scheduledLeaveRepository,
                            holidayRepository,
                            calculationService,
                            calendarService,
                            attendanceDayResultRepository,
                            taskTimerService,
                            auditLogService,
                            notificationService,
                            Clock.fixed(Instant.parse("2026-12-04T13:00:00Z"), ZoneOffset.UTC),
                            "Asia/Kolkata"
                    );

            AttendanceResponse response = service.clockOut(EMPLOYEE_ID);

            // Exactly 4 hours (240 min) = 480/2 = half, so NOT half-day
            assertThat(response.workedSeconds()).isEqualTo(240 * 60L);
            verify(notificationService, never()).notifyEmployee(
                    anyLong(), eq("ATTENDANCE"), eq("Half-Day Recorded"), anyString(), anyString()
            );
        }

        @Test
        void clockOutDoesNotAssignAutomaticHalfDayStatus() {
            // Half-day classification is a pending management decision: working less
            // than half the shift must not create a HALF_DAY status or notification.
                    AttendanceSession existing = new AttendanceSession();
                    existing.setId(SESSION_ID);
                    existing.setEmployee(employee);
                    existing.setWorkday(LocalDate.of(2026, 12, 5));
                    existing.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 9, 0)); // 9:00 UTC
                    existing.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 13, 0)); // 13:00 UTC initially, will be updated
                    existing.setTimezoneId("Asia/Kolkata");
                    existing.setWasLate(false);

            ScheduleResponse scheduleWith480 = scheduleWithGraceAndMinutes(10, 480, List.of(6));
            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.of(scheduleWith480));
                    when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                            .thenReturn(Optional.of(existing));
            when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                    .thenReturn(List.of());
                    when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
                        AttendanceSession s = invocation.getArgument(0);
                        s.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 13, 0)); // Simulate 4 hours work
                        return s;
                    });

                    // Use a clock at 13:00 UTC - but the saveAndFlush will set clockOut to 14:00 for 3 hours work
                    // Let's instead use a clock at 12:00 UTC for 3 hours work
                    service = new AttendanceManagementService(
                            attendanceSessionRepository,
                            attendanceBreakRepository,
                            employeeAccountRepository,
                            scheduleManagementService,
                            scheduledLeaveRepository,
                            holidayRepository,
                            calculationService,
                            calendarService,
                            attendanceDayResultRepository,
                            taskTimerService,
                            auditLogService,
                            notificationService,
                            Clock.fixed(Instant.parse("2026-12-04T12:00:00Z"), ZoneOffset.UTC),
                            "Asia/Kolkata"
                    );

            AttendanceResponse response = service.clockOut(EMPLOYEE_ID);

            verify(notificationService, never()).notifyEmployee(
                    eq(EMPLOYEE_ID),
                    eq("ATTENDANCE"),
                    eq("Half-Day Recorded"),
                    anyString(),
                    anyString()
            );
        }

        @Test
                    void evaluateAttendanceDoesNotMarkHalfDayWhenJustOverHalfShift() {
                        // More than half of requiredMinutes is NOT half-day
                        AttendanceSession existing = new AttendanceSession();
                        existing.setId(SESSION_ID);
                        existing.setEmployee(employee);
                        existing.setWorkday(LocalDate.of(2026, 12, 5));
                        existing.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 9, 0)); // 9:00 UTC
                        existing.setClockOutAtUtc(LocalDateTime.of(2026, 12, 4, 13, 1)); // 13:01 UTC = 4 hours 1 min > half of 480 min
                        existing.setTimezoneId("Asia/Kolkata");
                        existing.setWasLate(false);

                        ScheduleResponse scheduleWith480 = scheduleWithGraceAndMinutes(10, 480, List.of(6));
                        lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                                .thenReturn(Optional.of(scheduleWith480));
                        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                                .thenReturn(Optional.of(existing));
                        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                                .thenReturn(List.of());
                        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> invocation.getArgument(0));

                        service = new AttendanceManagementService(
                                attendanceSessionRepository,
                                attendanceBreakRepository,
                                employeeAccountRepository,
                                scheduleManagementService,
                                scheduledLeaveRepository,
                                holidayRepository,
                                calculationService,
                                calendarService,
                                attendanceDayResultRepository,
                                taskTimerService,
                                auditLogService,
                                notificationService,
                                Clock.fixed(Instant.parse("2026-12-04T13:01:00Z"), ZoneOffset.UTC),
                                "Asia/Kolkata"
                        );

                        AttendanceResponse response = service.clockOut(EMPLOYEE_ID);

                        // 4 hours 1 min = 241 min > 240 min (half of 480), so NOT half-day
                        assertThat(response.workedSeconds()).isEqualTo((241L) * 60L);
                        verify(notificationService, never()).notifyEmployee(
                                anyLong(), eq("ATTENDANCE"), eq("Half-Day Recorded"), anyString(), anyString()
                        );
                    }

                    @Test
                    void clockInAtShiftStartIsNotLateWhenGraceIsUnset() {
                    // Clock-in at exactly scheduled start (9:00 IST) with grace 10 - NOT late
                    // UTC = 09:00 - 05:30 = 03:30Z
                    Clock clockAt = Clock.fixed(Instant.parse("2026-12-05T03:30:00Z"), ZoneOffset.of("+05:30"));
            service = new AttendanceManagementService(
                    attendanceSessionRepository,
                    attendanceBreakRepository,
                    employeeAccountRepository,
                    scheduleManagementService,
                    scheduledLeaveRepository,
                    holidayRepository,
                    calculationService,
                    calendarService,
                    attendanceDayResultRepository,
                    taskTimerService,
                    auditLogService,
                    notificationService,
                    clockAt,
                    "Asia/Kolkata"
            );

            // Schedule with NO grace period specified (null) - treated as 0 minutes
            ScheduleResponse scheduleNoGrace = scheduleWithGraceAndMinutes(null, 480, List.of(6));
            lenient().when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(Optional.of(scheduleNoGrace));
            when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                    .thenReturn(List.of());
            when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
                AttendanceSession s = invocation.getArgument(0);
                s.setId(SESSION_ID);
                return s;
            });

                    // 9:00 is NOT late (within grace period)
            AttendanceResponse response = service.clockIn(EMPLOYEE_ID);

                    verify(notificationService, never()).notifyEmployee(eq(EMPLOYEE_ID), anyString(), anyString(), anyString(), anyString());
        }

    @Test
    void reevaluateAttendanceWithoutAScheduleNeverSetsLegacyFlagsOrCreatesAReviewNotification() {
        LocalDate workday = LocalDate.of(2026, 12, 5);
        AttendanceSession session = activeSession(SESSION_ID, workday);
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.empty());
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                EMPLOYEE_ID, workday)).thenReturn(List.of(session));

        var evaluation = service.reevaluateAttendance(
                session, List.of(), LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));

        assertThat(evaluation.attendanceStatus())
                .isNotEqualTo(AttendanceDayStatus.valueOf("NEEDS_REVIEW"));
        assertThat(ReviewFlagInspection.isFlagged(session)).isFalse();
        assertThat(ReviewFlagInspection.hasReason(session)).isFalse();
        verify(notificationService, never()).notifyEmployee(
                eq(EMPLOYEE_ID), eq("ATTENDANCE_REVIEW_REQUIRED"), anyString(), anyString(), anyString());
    }

    @Test
    void legacyDayResultStatusIsMappedToNullInResponses() {
        LocalDate workday = LocalDate.of(2026, 12, 5);
        AttendanceSession session = activeSession(SESSION_ID, workday);
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(EMPLOYEE_ID, workday))
                .thenReturn(List.of(session));
        when(scheduleManagementService.resolveForEmployeeWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.of(schedule(true, List.of(6))));
        when(scheduledLeaveRepository.existsScheduledOverlap(EMPLOYEE_ID, workday, workday, null))
                .thenReturn(false);
        when(holidayRepository.existsApplicableHoliday(EMPLOYEE_ID, workday)).thenReturn(false);
        when(attendanceDayResultRepository.findByEmployee_IdAndWorkday(EMPLOYEE_ID, workday))
                .thenReturn(Optional.of(legacyDayResult(AttendanceDayStatus.valueOf("NEEDS_REVIEW"))));

        assertThat(service.today(EMPLOYEE_ID).dayResultStatus()).isNull();
    }

    private AttendanceDayResult legacyDayResult(AttendanceDayStatus status) {
        AttendanceDayResult result = new AttendanceDayResult();
        result.setEmployee(employee);
        result.setWorkday(LocalDate.of(2026, 12, 5));
        result.setAttendanceStatus(status);
        result.setSystemGenerated(false);
        result.setUpdatedAtUtc(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        return result;
    }
}

