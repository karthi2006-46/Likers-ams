package com.likers.ams.attendance;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.attendance.api.AttendanceCorrectionRequest;
import com.likers.ams.attendance.api.AttendanceExplanationDecisionRequest;
import com.likers.ams.attendance.api.AttendanceReviewFlagRequest;
import com.likers.ams.attendance.api.EmployeeExplanationRequest;
import com.likers.ams.notification.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceReviewServiceTest {
    private static final Long ADMIN_ID = 9L;
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long SESSION_ID = 701L;
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final LocalDateTime CORRECTED_IN = LocalDateTime.parse("2026-12-05T08:00:00");
    private static final LocalDateTime CORRECTED_OUT = LocalDateTime.parse("2026-12-05T16:30:00");

    @Mock
    private AttendanceSessionRepository attendanceSessionRepository;
    @Mock
    private AttendanceBreakRepository attendanceBreakRepository;
    @Mock
    private AttendanceCorrectionRepository attendanceCorrectionRepository;
    @Mock
    private AttendanceDayResultRepository attendanceDayResultRepository;
    @Mock
    private AttendanceExplanationRepository attendanceExplanationRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;
    @Mock
    private AttendanceManagementService attendanceManagementService;

    private AttendanceReviewService service;

    @BeforeEach
    void setUp() {
        service = new AttendanceReviewService(
                attendanceSessionRepository,
                attendanceBreakRepository,
                attendanceCorrectionRepository,
                attendanceDayResultRepository,
                attendanceExplanationRepository,
                employeeAccountRepository,
                auditLogService,
                notificationService,
                attendanceManagementService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        
        // Mock reevaluateAttendance to return a valid evaluation
        var evaluation = new AttendanceManagementService.AttendanceEvaluation(
                AttendanceDayStatus.PRESENT,
                false,
                null,
                "1.1",
                30600L,
                0L
        );
            lenient().when(attendanceManagementService.reevaluateAttendance(any(AttendanceSession.class), anyList(), any(LocalDateTime.class)))
                .thenReturn(evaluation);
    }

    @Test
    void correctionLocksEmployeeBeforeSessionAndPreservesBeforeAndAfterValues() {
        AttendanceSession session = completedSession();
        when(attendanceSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());
        when(attendanceCorrectionRepository.save(any(AttendanceCorrection.class)))
                .thenAnswer(invocation -> {
                    AttendanceCorrection correction = invocation.getArgument(0);
                    correction.setId(88L);
                    return correction;
                });
        when(attendanceManagementService.adminResponse(SESSION_ID))
                .thenReturn(new AttendanceResponse(
                        SESSION_ID, EMPLOYEE_ID, LocalDate.parse("2026-12-05"),
                        CORRECTED_IN, CORRECTED_OUT, "Asia/Kolkata", AttendanceState.COMPLETED,
                        30600, 0, List.of(), AttendanceDayType.WORKING_DAY, null,
                        null, null, null, 0, false, false, null
                ));

        AttendanceResponse response = service.correct(
                SESSION_ID,
                new AttendanceCorrectionRequest(CORRECTED_IN, CORRECTED_OUT, "Verified against approved timesheet"),
                ADMIN_ID
        );

        assertThat(response.clockInAtUtc()).isEqualTo(CORRECTED_IN);
        assertThat(response.clockOutAtUtc()).isEqualTo(CORRECTED_OUT);
        InOrder lockOrder = inOrder(employeeAccountRepository, attendanceSessionRepository);
        lockOrder.verify(employeeAccountRepository).findByIdForUpdate(EMPLOYEE_ID);
        lockOrder.verify(attendanceSessionRepository).findByIdForUpdate(SESSION_ID);
        verify(attendanceCorrectionRepository).save(org.mockito.ArgumentMatchers.argThat(correction ->
                CORRECTED_IN.equals(correction.getAfterValues().get("clockInAtUtc"))
                        && LocalDateTime.parse("2026-12-04T20:00:00")
                        .equals(correction.getBeforeValues().get("clockInAtUtc"))
                        && "Verified against approved timesheet".equals(correction.getReason())
        ));
        verify(attendanceSessionRepository, never()).save(any(AttendanceSession.class));
        verify(attendanceSessionRepository).saveAndFlush(session);
    }

    @Test
    void autoClosedSessionCanBeCorrectedByAdminWithBeforeAndAfterAudit() {
        AttendanceSession session = completedSession();
        session.setClockOutAtUtc(LocalDateTime.of(2026, 12, 5, 18, 29, 59));
        session.setClockOutSource("AUTO_CLOSE");
        session.setAutoClosedAtUtc(LocalDateTime.of(2026, 12, 5, 18, 30, 5));
        session.setAutoClosePolicyVersion("END_OF_DAY_AUTO_CLOSE_V1");
        when(attendanceSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        when(attendanceCorrectionRepository.save(any(AttendanceCorrection.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID))
                .thenReturn(employee(ADMIN_ID, EmployeeRole.ADMIN));
        when(attendanceManagementService.adminResponse(SESSION_ID))
                .thenReturn(new AttendanceResponse(
                        SESSION_ID, EMPLOYEE_ID, LocalDate.parse("2026-12-05"),
                        CORRECTED_IN, CORRECTED_OUT, "Asia/Kolkata", AttendanceState.COMPLETED,
                        30600, 0, List.of(), AttendanceDayType.WORKING_DAY, null,
                        null, null, null, 0, false, false, null
                ));

        AttendanceResponse response = service.correct(
                SESSION_ID,
                new AttendanceCorrectionRequest(CORRECTED_IN, CORRECTED_OUT, "Corrected after auto-close"),
                ADMIN_ID
        );

        assertThat(response.clockOutAtUtc()).isEqualTo(CORRECTED_OUT);
        assertThat(session.getClockOutAtUtc()).isEqualTo(CORRECTED_OUT);
        assertThat(session.getClockOutSource()).isEqualTo("ADMIN_CORRECTION");
        assertThat(session.getAutoClosedAtUtc()).isNotNull();
        verify(attendanceCorrectionRepository).save(org.mockito.ArgumentMatchers.argThat(correction ->
                LocalDateTime.of(2026, 12, 5, 18, 29, 59)
                        .equals(correction.getBeforeValues().get("clockOutAtUtc"))
                        && CORRECTED_OUT.equals(correction.getAfterValues().get("clockOutAtUtc"))
        ));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("ATTENDANCE_CORRECTED"),
                eq("ATTENDANCE_SESSION"),
                eq(SESSION_ID.toString()),
                anyMap(),
                anyMap(),
                eq("Corrected after auto-close")
        );
    }

    @Test
    void rejectsClockOutBeforeClockInWithoutChangingSession() {
        AttendanceSession session = completedSession();
        when(attendanceSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));

        assertThatThrownBy(() -> service.correct(
                SESSION_ID,
                new AttendanceCorrectionRequest(CORRECTED_OUT, CORRECTED_IN, "Invalid times"),
                ADMIN_ID
        )).isInstanceOf(AttendanceConflictException.class);

        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
        verify(attendanceCorrectionRepository, never()).save(any(AttendanceCorrection.class));
    }

    @Test
    void correctionRejectsTimesThatExcludeACompletedBreak() {
        AttendanceSession session = completedSession();
        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setStartedAtUtc(LocalDateTime.parse("2026-12-05T15:00:00"));
        attendanceBreak.setEndedAtUtc(LocalDateTime.parse("2026-12-05T16:45:00"));
        when(attendanceSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(attendanceBreak));

        assertThatThrownBy(() -> service.correct(
                SESSION_ID,
                new AttendanceCorrectionRequest(CORRECTED_IN, CORRECTED_OUT, "Correct shift"),
                ADMIN_ID
        )).isInstanceOf(AttendanceConflictException.class);

        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
        verify(attendanceCorrectionRepository, never()).save(any(AttendanceCorrection.class));
    }

    @Test
    void flagsCompletedSessionAndNotifiesItsEmployee() {
        AttendanceSession session = completedSession();
        when(attendanceSessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);

        var response = service.flagForReview(
                SESSION_ID, new AttendanceReviewFlagRequest("Verify recorded shift"), ADMIN_ID
        );

        assertThat(response.reviewReason()).isEqualTo("Verify recorded shift");
        assertThat(session.isNeedsReview()).isTrue();
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("ATTENDANCE_REVIEW_FLAGGED"), eq("ATTENDANCE_SESSION"),
                eq(SESSION_ID.toString()), any(), any(), eq("Verify recorded shift")
        );
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("ATTENDANCE_REVIEW_REQUIRED"), any(), any(),
                org.mockito.ArgumentMatchers.argThat(key -> key.startsWith("ATTENDANCE_REVIEW:701:FLAGGED:"))
        );
    }

    @Test
    void employeeExplanationCreatesReviewOnlyResultAndDoesNotMutateAttendanceSession() {
        AttendanceSession session = completedSession();
        session.setNeedsReview(true);
        session.setReviewReason("Verify recorded shift");
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdAndEmployee_Id(SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceDayResultRepository.findByAttendanceSession_Id(SESSION_ID)).thenReturn(Optional.empty());
        when(attendanceDayResultRepository.saveAndFlush(any(AttendanceDayResult.class)))
                .thenAnswer(invocation -> {
                    AttendanceDayResult result = invocation.getArgument(0);
                    result.setId(91L);
                    return result;
                });
        when(attendanceExplanationRepository.existsByAttendanceDayResult_IdAndDecision(
                91L, AttendanceExplanationDecision.PENDING
        )).thenReturn(false);
        when(attendanceExplanationRepository.save(any(AttendanceExplanation.class)))
                .thenAnswer(invocation -> {
                    AttendanceExplanation explanation = invocation.getArgument(0);
                    explanation.setId(92L);
                    return explanation;
                });

        var response = service.submitExplanation(
                EMPLOYEE_ID,
                SESSION_ID,
                new EmployeeExplanationRequest("Terminal unavailable", "Network outage ticket 18")
        );

        assertThat(response.decision()).isEqualTo(AttendanceExplanationDecision.PENDING);
        assertThat(response.attendanceSessionId()).isEqualTo(SESSION_ID);
        assertThat(session.getClockOutAtUtc()).isEqualTo(LocalDateTime.parse("2026-12-05T04:00:00"));
        verify(attendanceDayResultRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(result ->
                result.getAttendanceStatus() == AttendanceDayStatus.NEEDS_REVIEW
                        && !result.isSystemGenerated()
                        && result.getPolicyVersion() == null
        ));
        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void employeeExplanationMarksAnExistingDayResultForReviewWithoutChangingPayTreatment() {
        AttendanceSession session = completedSession();
        session.setNeedsReview(true);
        AttendanceDayResult result = new AttendanceDayResult();
        result.setId(91L);
        result.setEmployee(session.getEmployee());
        result.setAttendanceSession(session);
        result.setWorkday(session.getWorkday());
        result.setAttendanceStatus(AttendanceDayStatus.PRESENT);
        result.setPayTreatment(AttendancePayTreatment.PAID);
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdAndEmployee_Id(SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(attendanceDayResultRepository.findByAttendanceSession_Id(SESSION_ID)).thenReturn(Optional.of(result));
        when(attendanceDayResultRepository.saveAndFlush(result)).thenReturn(result);
        when(attendanceExplanationRepository.existsByAttendanceDayResult_IdAndDecision(
                91L, AttendanceExplanationDecision.PENDING
        )).thenReturn(false);
        when(attendanceExplanationRepository.save(any(AttendanceExplanation.class)))
                .thenAnswer(invocation -> {
                    AttendanceExplanation explanation = invocation.getArgument(0);
                    explanation.setId(92L);
                    return explanation;
                });

        service.submitExplanation(
                EMPLOYEE_ID,
                SESSION_ID,
                new EmployeeExplanationRequest("Terminal unavailable", null)
        );

        assertThat(result.getAttendanceStatus()).isEqualTo(AttendanceDayStatus.NEEDS_REVIEW);
        assertThat(result.getPayTreatment()).isEqualTo(AttendancePayTreatment.PAID);
        verify(attendanceDayResultRepository).saveAndFlush(result);
        verify(attendanceSessionRepository, never()).saveAndFlush(any(AttendanceSession.class));
    }

    @Test
    void adminDecisionClosesReviewAndNotifiesEmployeeWithoutSettingPayTreatment() {
        AttendanceSession session = completedSession();
        session.setNeedsReview(true);
        session.setReviewReason("Verify recorded shift");
        AttendanceDayResult result = new AttendanceDayResult();
        result.setId(91L);
        result.setEmployee(session.getEmployee());
        result.setAttendanceSession(session);
        result.setWorkday(session.getWorkday());
        result.setAttendanceStatus(AttendanceDayStatus.NEEDS_REVIEW);
        AttendanceExplanation explanation = new AttendanceExplanation();
        explanation.setId(92L);
        explanation.setAttendanceDayResult(result);
        explanation.setEmployee(session.getEmployee());
        explanation.setReason("Terminal was unavailable");
        explanation.setDecision(AttendanceExplanationDecision.PENDING);
        explanation.setCreatedAtUtc(LocalDateTime.parse("2026-12-05T09:00:00"));
        when(attendanceExplanationRepository.findByIdForUpdate(92L)).thenReturn(Optional.of(explanation));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(attendanceSessionRepository.findByIdForUpdate(SESSION_ID)).thenReturn(Optional.of(session));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID))
                .thenReturn(employee(ADMIN_ID, EmployeeRole.ADMIN));
        when(attendanceSessionRepository.saveAndFlush(session)).thenReturn(session);
        when(attendanceExplanationRepository.save(explanation)).thenReturn(explanation);

        var response = service.decideExplanation(
                92L,
                new AttendanceExplanationDecisionRequest(
                        AttendanceExplanationDecision.ACCEPTED, "Evidence reviewed"
                ),
                ADMIN_ID
        );

        assertThat(response.decision()).isEqualTo(AttendanceExplanationDecision.ACCEPTED);
        assertThat(session.isNeedsReview()).isFalse();
        assertThat(result.getPayTreatment()).isNull();
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("ATTENDANCE_REVIEW_ACCEPTED"), any(), any(),
                eq("ATTENDANCE_REVIEW:92:ACCEPTED")
        );
    }

    private AttendanceSession completedSession() {
        AttendanceSession session = new AttendanceSession();
        session.setId(SESSION_ID);
        session.setEmployee(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE));
        session.setWorkday(LocalDate.parse("2026-12-05"));
        session.setClockInAtUtc(LocalDateTime.parse("2026-12-04T20:00:00"));
        session.setClockOutAtUtc(LocalDateTime.parse("2026-12-05T04:00:00"));
        session.setTimezoneId("Asia/Kolkata");
        session.setClockInSource("EMPLOYEE_WEB");
        session.setClockOutSource("EMPLOYEE_WEB");
        session.setCreatedAtUtc(LocalDateTime.parse("2026-12-04T20:00:00"));
        session.setUpdatedAtUtc(LocalDateTime.parse("2026-12-05T04:00:00"));
        return session;
    }

    private EmployeeAccount employee(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        return account;
    }
}
