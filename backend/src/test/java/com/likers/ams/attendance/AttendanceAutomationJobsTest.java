package com.likers.ams.attendance;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.settings.BusinessSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Policy 4.12 examples 5, 8 and 9 plus "run every job twice" idempotency checks.
 */
@ExtendWith(MockitoExtension.class)
class AttendanceAutomationJobsTest {
    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z"); // 20:30 IST
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LocalDate WORKDAY = LocalDate.of(2026, 12, 5);
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ADMIN_ID = 7L;
    private static final Long SESSION_ID = 701L;

    @Mock private AttendanceSessionRepository attendanceSessionRepository;
    @Mock private AttendanceBreakRepository attendanceBreakRepository;
    @Mock private AttendanceDayResultRepository attendanceDayResultRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private AttendanceCalendarService calendarService;
    @Mock private NotificationService notificationService;
    @Mock private BusinessSettings businessSettings;
    private final AttendanceCalculationService calculationService = new AttendanceCalculationService();

    private EmployeeAccount employee;
    private EmployeeAccount admin;

    @BeforeEach
    void setUp() {
        employee = account(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        admin = account(ADMIN_ID, EmployeeRole.ADMIN);
    }

    @Nested
    class IncompleteDetection {
        private AttendanceIncompleteService service;

        @BeforeEach
        void setUp() {
            service = new AttendanceIncompleteService(
                    attendanceSessionRepository,
                    attendanceBreakRepository,
                    calendarService,
                    businessSettings,
                    notificationService,
                    CLOCK,
                    "Asia/Kolkata"
            );
        }

        @Test
        void nothingIsMarkedWhenTheCutoffIsNotConfigured() {
            when(businessSettings.missingSignOutCutoffMinutes()).thenReturn(Optional.empty());

            service.detectIncompleteSessions();

            verifyNoInteractions(attendanceSessionRepository, notificationService);
        }

        @Test
        void marksAnOpenSessionIncompleteOnceAndNeverWritesAClockOut() {
            AttendanceSession session = session(openSession());
            when(businessSettings.missingSignOutCutoffMinutes()).thenReturn(Optional.of(60));
            when(attendanceSessionRepository.findByClockOutAtUtcIsNull()).thenReturn(List.of(session));
            when(calendarService.scheduleFor(EMPLOYEE_ID, WORKDAY)).thenReturn(fixedSchedule());
            when(attendanceBreakRepository
                    .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                    .thenReturn(Optional.empty());

            service.detectIncompleteSessions();
            service.detectIncompleteSessions();

            assertThat(session.getClockOutAtUtc()).isNull();
            assertThat(session.getAttendanceDayStatus()).isEqualTo("INCOMPLETE");
            assertThat(ReviewFlagInspection.isFlagged(session)).isFalse();
            assertThat(ReviewFlagInspection.hasReason(session)).isFalse();
            verify(attendanceSessionRepository, times(1)).saveAndFlush(session);
            verify(notificationService, times(1)).notifyEmployee(
                    eq(EMPLOYEE_ID), anyString(), anyString(), anyString(),
                    eq("MISSING_SIGN_OUT:42:2026-12-05"));
        }

        @Test
        void doesNotMarkBeforeTheCutoffPasses() {
            AttendanceSession session = session(openSession());
            when(businessSettings.missingSignOutCutoffMinutes()).thenReturn(Optional.of(600));
            when(attendanceSessionRepository.findByClockOutAtUtcIsNull()).thenReturn(List.of(session));
            when(calendarService.scheduleFor(EMPLOYEE_ID, WORKDAY)).thenReturn(fixedSchedule());

            service.detectIncompleteSessions();

            verify(attendanceSessionRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class BreakOverLimit {
        private BreakOverLimitService service;

        @BeforeEach
        void setUp() {
            service = new BreakOverLimitService(
                    attendanceBreakRepository,
                    attendanceSessionRepository,
                    employeeAccountRepository,
                    calendarService,
                    calculationService,
                    notificationService,
                    CLOCK,
                    "Asia/Kolkata"
            );
        }

        @Test
        void example5NotifiesOnceWhenBreakTimeExceedsTheAllowance() {
            AttendanceSession session = session(openSession());
            AttendanceBreak running = breakRecord(3L, session,
                    LocalDateTime.of(2026, 12, 5, 14, 0), null);
            when(attendanceBreakRepository.findByEndedAtUtcIsNull()).thenReturn(List.of(running));
            when(attendanceBreakRepository
                    .findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
                            EMPLOYEE_ID, WORKDAY))
                    .thenReturn(List.of(
                            breakRecord(1L, session, LocalDateTime.of(2026, 12, 5, 12, 0), LocalDateTime.of(2026, 12, 5, 12, 30)),
                            breakRecord(2L, session, LocalDateTime.of(2026, 12, 5, 13, 0), LocalDateTime.of(2026, 12, 5, 13, 45)),
                            running
                    ));
            when(calendarService.scheduleFor(EMPLOYEE_ID, WORKDAY)).thenReturn(fixedSchedule());
            when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.ADMIN), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(admin)));

            service.checkBreaks();
            service.checkBreaks();

            ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
            verify(notificationService, times(6)).notifyEmployee(
                    anyLong(), anyString(), anyString(), anyString(), keys.capture());
            assertThat(keys.getAllValues().stream()
                    .filter(key -> key.startsWith("BREAK_OVER_LIMIT"))
                    .toList()).hasSize(4).containsOnly("BREAK_OVER_LIMIT:42:2026-12-05");
        }

        @Test
        void noNotificationWithinTheAllowance() {
            AttendanceSession session = session(openSession());
            AttendanceBreak running = breakRecord(1L, session,
                    LocalDateTime.of(2026, 12, 5, 14, 0), null);
            when(attendanceBreakRepository.findByEndedAtUtcIsNull()).thenReturn(List.of(running));
            when(attendanceBreakRepository
                    .findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
                            EMPLOYEE_ID, WORKDAY))
                    .thenReturn(List.of(running));
            when(calendarService.scheduleFor(EMPLOYEE_ID, WORKDAY)).thenReturn(fixedSchedule());

            service.checkBreaks();

            verify(notificationService, never()).notifyEmployee(
                    anyLong(), anyString(), anyString(), anyString(), startsWith("BREAK_OVER_LIMIT"));
        }
    }

    @Nested
    class EndOfDayAbsence {
        private AttendanceEndOfDayService service;
        private final Set<String> savedResults = new HashSet<>();

        @BeforeEach
        void setUp() {
            service = new AttendanceEndOfDayService(
                    employeeAccountRepository,
                    attendanceSessionRepository,
                    attendanceDayResultRepository,
                    calendarService,
                    CLOCK,
                    "Asia/Kolkata"
            );
            lenient().when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.EMPLOYEE), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(employee)));
            lenient().when(calendarService.scheduleFor(eq(EMPLOYEE_ID), any())).thenReturn(fixedSchedule());
            lenient().when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any()))
                    .thenReturn(AttendanceDayType.WORKING_DAY);
            lenient().when(attendanceSessionRepository.existsByEmployee_IdAndWorkday(eq(EMPLOYEE_ID), any()))
                    .thenReturn(false);
            lenient().when(attendanceDayResultRepository.existsByEmployee_IdAndWorkday(eq(EMPLOYEE_ID), any()))
                    .thenAnswer(invocation -> savedResults.contains(
                            invocation.getArgument(0) + ":" + invocation.getArgument(1)));
            lenient().when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                    .thenReturn(Optional.of(employee));
            lenient().when(attendanceDayResultRepository.saveAndFlush(any(AttendanceDayResult.class)))
                    .thenAnswer(invocation -> {
                        AttendanceDayResult result = invocation.getArgument(0);
                        savedResults.add(result.getEmployee().getId() + ":" + result.getWorkday());
                        return result;
                    });
        }

        @Test
        void example8RecordsAbsentOnceWhenRunTwice() {
            service.markAbsences();
            service.markAbsences();

            ArgumentCaptor<AttendanceDayResult> results = ArgumentCaptor.forClass(AttendanceDayResult.class);
            verify(attendanceDayResultRepository, times(2)).saveAndFlush(results.capture());
            assertThat(results.getAllValues())
                    .allMatch(result -> result.getAttendanceStatus() == AttendanceDayStatus.ABSENT)
                    .allMatch(AttendanceDayResult::isSystemGenerated);
        }

        @Test
        void leaveDaysAreNeverMarkedAbsent() {
            when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any())).thenReturn(AttendanceDayType.LEAVE);

            service.markAbsences();

            verify(attendanceDayResultRepository, never()).saveAndFlush(any());
        }

        @Test
        void anExistingSessionPreventsAbsence() {
            when(attendanceSessionRepository.existsByEmployee_IdAndWorkday(eq(EMPLOYEE_ID), any())).thenReturn(true);

            service.markAbsences();

            verify(attendanceDayResultRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class LateStreak {
        private LateStreakService service;

        @BeforeEach
        void setUp() {
            service = new LateStreakService(
                    attendanceSessionRepository,
                    calendarService,
                    employeeAccountRepository,
                    notificationService,
                    CLOCK,
                    "Asia/Kolkata"
            );
            when(attendanceSessionRepository.findByWorkdayAndWasLateTrue(WORKDAY))
                    .thenReturn(List.of(lateSession(WORKDAY)));
            lenient().when(calendarService.scheduleFor(eq(EMPLOYEE_ID), any())).thenReturn(fixedSchedule());
            lenient().when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.ADMIN), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(admin)));
        }

        @Test
        void example9LeaveInBetweenDoesNotBreakTheStreakAndTheKeyIsStable() {
            when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any())).thenAnswer(invocation -> {
                LocalDate day = invocation.getArgument(1);
                return day.equals(WORKDAY.minusDays(1)) ? AttendanceDayType.LEAVE : AttendanceDayType.WORKING_DAY;
            });
            when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(eq(EMPLOYEE_ID), any()))
                    .thenAnswer(invocation -> {
                        LocalDate day = invocation.getArgument(1);
                        if (day.isBefore(WORKDAY.minusDays(3))) {
                            return List.of();
                        }
                        return List.of(lateSession(day));
                    });

            service.checkLateStreaks();
            service.checkLateStreaks();

            ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
            verify(notificationService, times(4)).notifyEmployee(
                    anyLong(), anyString(), anyString(), anyString(), keys.capture());
            assertThat(keys.getAllValues()).containsOnly("LATE_STREAK:42:2026-12-05");
        }

        @Test
        void anOnTimeDayEndsTheStreak() {
            when(calendarService.dayType(eq(EMPLOYEE_ID), any(), any()))
                    .thenReturn(AttendanceDayType.WORKING_DAY);
            when(attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(eq(EMPLOYEE_ID), any()))
                    .thenAnswer(invocation -> {
                        LocalDate day = invocation.getArgument(1);
                        AttendanceSession session = lateSession(day);
                        if (day.equals(WORKDAY.minusDays(1))) {
                            session.setWasLate(false);
                        }
                        return List.of(session);
                    });

            service.checkLateStreaks();

            verify(notificationService, never()).notifyEmployee(
                    anyLong(), anyString(), anyString(), anyString(), startsWith("LATE_STREAK"));
        }
    }

    private EmployeeAccount account(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        return account;
    }

    private AttendanceSession openSession() {
        AttendanceSession session = new AttendanceSession();
        session.setEmployee(employee);
        session.setWorkday(WORKDAY);
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 5, 3, 30));
        session.setTimezoneId("Asia/Kolkata");
        session.setClockInSource("EMPLOYEE_WEB");
        session.setAttendanceDayStatus("PRESENT");
        return session;
    }

    private AttendanceSession session(AttendanceSession session) {
        session.setId(SESSION_ID);
        return session;
    }

    private AttendanceSession lateSession(LocalDate workday) {
        AttendanceSession session = new AttendanceSession();
        session.setId(900L);
        session.setEmployee(employee);
        session.setWorkday(workday);
        session.setWasLate(true);
        return session;
    }

    private AttendanceBreak breakRecord(
            Long id, AttendanceSession session, LocalDateTime start, LocalDateTime end) {
        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setId(id);
        attendanceBreak.setAttendanceSession(session);
        attendanceBreak.setEmployee(employee);
        attendanceBreak.setStartedAtUtc(start);
        attendanceBreak.setEndedAtUtc(end);
        return attendanceBreak;
    }

    private ScheduleResponse fixedSchedule() {
        return new ScheduleResponse(
                17L,
                "Fixed 9-18",
                ScheduleType.FIXED,
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                null,
                null,
                null,
                10,
                null,
                List.of(1, 2, 3, 4, 5, 6, 7),
                true,
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }
}
