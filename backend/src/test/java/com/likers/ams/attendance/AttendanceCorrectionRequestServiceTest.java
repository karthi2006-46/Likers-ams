package com.likers.ams.attendance;

import com.likers.ams.attendance.api.CorrectionDecisionRequest;
import com.likers.ams.attendance.api.CorrectionRequestSubmission;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.notification.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceCorrectionRequestServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LocalDate WORKDAY = LocalDate.of(2026, 12, 5);
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ADMIN_ID = 7L;
    private static final Long SESSION_ID = 701L;
    private static final Long REQUEST_ID = 90L;

    @Mock private AttendanceCorrectionRequestRepository requestRepository;
    @Mock private AttendanceSessionRepository attendanceSessionRepository;
    @Mock private AttendanceBreakRepository attendanceBreakRepository;
    @Mock private AttendanceCorrectionRepository attendanceCorrectionRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private AttendanceManagementService attendanceManagementService;
    @Mock private AttendanceCalendarService calendarService;
    @Mock private AuditLogService auditLogService;
    @Mock private NotificationService notificationService;

    private AttendanceCorrectionRequestService service;
    private EmployeeAccount employee;
    private EmployeeAccount admin;
    private AttendanceSession session;

    @BeforeEach
    void setUp() {
        service = new AttendanceCorrectionRequestService(
                requestRepository,
                attendanceSessionRepository,
                attendanceBreakRepository,
                attendanceCorrectionRepository,
                employeeAccountRepository,
                attendanceManagementService,
                calendarService,
                auditLogService,
                notificationService,
                CLOCK
        );
        employee = account(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        admin = account(ADMIN_ID, EmployeeRole.ADMIN);
        session = new AttendanceSession();
        session.setId(SESSION_ID);
        session.setEmployee(employee);
        session.setWorkday(WORKDAY);
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 5, 3, 30));
        session.setClockOutAtUtc(LocalDateTime.of(2026, 12, 5, 12, 30));
        session.setTimezoneId("Asia/Kolkata");
    }

    @Test
    void submitCreatesAPendingRequestAndNotifiesAdmins() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findByIdAndEmployee_Id(SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(requestRepository.existsByAttendanceSession_IdAndStatus(
                SESSION_ID, CorrectionRequestStatus.PENDING)).thenReturn(false);
        when(requestRepository.saveAndFlush(any(AttendanceCorrectionRequest.class))).thenAnswer(invocation -> {
            AttendanceCorrectionRequest request = invocation.getArgument(0);
            request.setId(REQUEST_ID);
            return request;
        });
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.ADMIN), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(admin)));

        var response = service.submit(
                EMPLOYEE_ID,
                SESSION_ID,
                new CorrectionRequestSubmission(
                        CorrectionRequestType.INCORRECT_CLOCK_OUT,
                        "Clock-out was wrong",
                        null,
                        LocalDateTime.of(2026, 12, 5, 13, 0),
                        null,
                        null,
                        null,
                        null
                )
        );

        assertThat(response.status()).isEqualTo(CorrectionRequestStatus.PENDING);
        verify(notificationService).notifyEmployee(
                eq(ADMIN_ID), anyString(), anyString(), anyString(),
                eq("CORRECTION_SUBMITTED:90"));
    }

    @Test
    void submitRejectsAMissingRequestedValue() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findByIdAndEmployee_Id(SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(session));

        assertThatThrownBy(() -> service.submit(
                EMPLOYEE_ID,
                SESSION_ID,
                new CorrectionRequestSubmission(
                        CorrectionRequestType.INCORRECT_CLOCK_IN,
                        "Missing value",
                        null, null, null, null, null, null
                )
        )).isInstanceOf(AttendanceValidationException.class);

        verify(requestRepository, never()).saveAndFlush(any());
    }

    @Test
    void approveAppliesTheCorrectionAndRecalculates() {
        AttendanceCorrectionRequest request = pending(
                CorrectionRequestType.INCORRECT_CLOCK_OUT,
                LocalDateTime.of(2026, 12, 5, 13, 0),
                null
        );
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());
        when(attendanceManagementService.reevaluateAttendance(any(), any(), any()))
                .thenReturn(new AttendanceManagementService.AttendanceEvaluation(
                        AttendanceDayStatus.PRESENT, false, null, "1.1", 30600, 0));
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(attendanceCorrectionRepository.save(any(AttendanceCorrection.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(requestRepository.saveAndFlush(any(AttendanceCorrectionRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);

        var response = service.decide(
                ADMIN_ID, REQUEST_ID, new CorrectionDecisionRequest(CorrectionRequestStatus.APPROVED, "Verified"));

        assertThat(session.getClockOutAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 5, 13, 0));
        assertThat(response.status()).isEqualTo(CorrectionRequestStatus.APPROVED);
        verify(attendanceCorrectionRepository).save(any(AttendanceCorrection.class));
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), anyString(), anyString(), anyString(),
                eq("CORRECTION_APPROVED:90"));
    }

    @Test
    void approveCorrectsOnlyTheTargetSessionAmongSeveralOnTheSameWorkday() {
        AttendanceSession earlier = new AttendanceSession();
        earlier.setId(700L);
        earlier.setEmployee(employee);
        earlier.setWorkday(WORKDAY);
        earlier.setClockInAtUtc(LocalDateTime.of(2026, 12, 5, 3, 30));
        earlier.setClockOutAtUtc(LocalDateTime.of(2026, 12, 5, 7, 30));
        AttendanceSession later = new AttendanceSession();
        later.setId(702L);
        later.setEmployee(employee);
        later.setWorkday(WORKDAY);
        later.setClockInAtUtc(LocalDateTime.of(2026, 12, 5, 13, 30));
        later.setClockOutAtUtc(LocalDateTime.of(2026, 12, 5, 17, 30));

        AttendanceCorrectionRequest request = pending(
                CorrectionRequestType.INCORRECT_CLOCK_OUT,
                LocalDateTime.of(2026, 12, 5, 13, 0),
                null
        );
        request.setAttendanceSession(session);
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());
        when(attendanceManagementService.reevaluateAttendance(any(), any(), any()))
                .thenReturn(new AttendanceManagementService.AttendanceEvaluation(
                        AttendanceDayStatus.PRESENT, false, null, "1.1", 30600, 0));
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(attendanceCorrectionRepository.save(any(AttendanceCorrection.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(requestRepository.saveAndFlush(any(AttendanceCorrectionRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);

        var response = service.decide(
                ADMIN_ID, REQUEST_ID, new CorrectionDecisionRequest(CorrectionRequestStatus.APPROVED, "Verified"));

        assertThat(response.status()).isEqualTo(CorrectionRequestStatus.APPROVED);
        assertThat(session.getClockOutAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 5, 13, 0));
        assertThat(earlier.getClockOutAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 5, 7, 30));
        assertThat(later.getClockOutAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 5, 17, 30));
        verify(attendanceSessionRepository).saveAndFlush(session);
        verify(attendanceCorrectionRepository).save(any(AttendanceCorrection.class));
    }

    @Test
    void approveCanMoveASessionToADateThatAlreadyHasSessionsForFlexibleSchedules() {
        LocalDate targetWorkday = LocalDate.of(2026, 12, 6);
        AttendanceCorrectionRequest request = pending(
                CorrectionRequestType.INCORRECT_ATTENDANCE_DATE, null, null);
        request.setRequestedWorkday(targetWorkday);
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(calendarService.scheduleFor(EMPLOYEE_ID, targetWorkday)).thenReturn(flexibleSchedule());
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());
        when(attendanceManagementService.reevaluateAttendance(any(), any(), any()))
                .thenReturn(new AttendanceManagementService.AttendanceEvaluation(
                        AttendanceDayStatus.PRESENT, false, null, "1.1", 30600, 0));
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(attendanceCorrectionRepository.save(any(AttendanceCorrection.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(requestRepository.saveAndFlush(any(AttendanceCorrectionRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);

        var response = service.decide(
                ADMIN_ID, REQUEST_ID, new CorrectionDecisionRequest(CorrectionRequestStatus.APPROVED, "Verified"));

        assertThat(response.status()).isEqualTo(CorrectionRequestStatus.APPROVED);
        assertThat(session.getWorkday()).isEqualTo(targetWorkday);
    }

    @Test
    void nobodyCanApproveTheirOwnRequest() {
        AttendanceCorrectionRequest request = pending(
                CorrectionRequestType.INCORRECT_CLOCK_OUT,
                LocalDateTime.of(2026, 12, 5, 13, 0),
                null
        );
        request.setEmployee(admin);
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.decide(
                ADMIN_ID, REQUEST_ID, new CorrectionDecisionRequest(CorrectionRequestStatus.APPROVED, "Mine")))
                .isInstanceOf(AttendanceConflictException.class)
                .hasMessageContaining("own");

        verify(attendanceSessionRepository, never()).findByIdForUpdate(anyLong());
    }

    @Test
    void rejectLeavesTheSessionUntouched() {
        AttendanceCorrectionRequest request = pending(
                CorrectionRequestType.INCORRECT_CLOCK_OUT,
                LocalDateTime.of(2026, 12, 5, 13, 0),
                null
        );
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));
        when(requestRepository.saveAndFlush(any(AttendanceCorrectionRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);
        LocalDateTime originalClockOut = session.getClockOutAtUtc();

        var response = service.decide(
                ADMIN_ID, REQUEST_ID, new CorrectionDecisionRequest(CorrectionRequestStatus.REJECTED, "Not enough evidence"));

        assertThat(response.status()).isEqualTo(CorrectionRequestStatus.REJECTED);
        assertThat(session.getClockOutAtUtc()).isEqualTo(originalClockOut);
        verify(attendanceSessionRepository, never()).saveAndFlush(any());
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), anyString(), anyString(), anyString(),
                eq("CORRECTION_REJECTED:90"));
    }

    private AttendanceCorrectionRequest pending(
            CorrectionRequestType type,
            LocalDateTime requestedClockOut,
            LocalDateTime requestedClockIn
    ) {
        AttendanceCorrectionRequest request = new AttendanceCorrectionRequest();
        request.setId(REQUEST_ID);
        request.setEmployee(employee);
        request.setAttendanceSession(session);
        request.setCorrectionType(type);
        request.setStatus(CorrectionRequestStatus.PENDING);
        request.setReason("Please fix this");
        request.setRequestedClockOutAtUtc(requestedClockOut);
        request.setRequestedClockInAtUtc(requestedClockIn);
        request.setRequestedAtUtc(LocalDateTime.of(2026, 12, 5, 14, 0));
        request.setUpdatedAtUtc(LocalDateTime.of(2026, 12, 5, 14, 0));
        return request;
    }

    private com.likers.ams.schedule.api.ScheduleResponse flexibleSchedule() {
        return new com.likers.ams.schedule.api.ScheduleResponse(
                18L, "Flexible", com.likers.ams.schedule.ScheduleType.FLEXIBLE_DAILY,
                null, null, 480, null, null, null, null,
                List.of(1, 2, 3, 4, 5, 6, 7), true,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    private EmployeeAccount account(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        return account;
    }
}
