package com.likers.ams.attendance;

import com.likers.ams.attendance.api.AttendanceCorrectionRequest;
import com.likers.ams.attendance.api.AttendanceExplanationDecisionRequest;
import com.likers.ams.attendance.api.AttendanceExplanationResponse;
import com.likers.ams.attendance.api.AttendanceReviewItem;
import com.likers.ams.attendance.api.AttendanceReviewPageResponse;
import com.likers.ams.attendance.api.EmployeeExplanationRequest;
import com.likers.ams.attendance.api.AttendanceReviewFlagRequest;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.notification.NotificationService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AttendanceReviewService {
    private static final String ADMIN_CORRECTION_SOURCE = "ADMIN_CORRECTION";

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final AttendanceCorrectionRepository attendanceCorrectionRepository;
    private final AttendanceDayResultRepository attendanceDayResultRepository;
    private final AttendanceExplanationRepository attendanceExplanationRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final AttendanceManagementService attendanceManagementService;
    private final Clock clock;

    public AttendanceReviewService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            AttendanceCorrectionRepository attendanceCorrectionRepository,
            AttendanceDayResultRepository attendanceDayResultRepository,
            AttendanceExplanationRepository attendanceExplanationRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            NotificationService notificationService,
            AttendanceManagementService attendanceManagementService,
            Clock clock
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.attendanceCorrectionRepository = attendanceCorrectionRepository;
        this.attendanceDayResultRepository = attendanceDayResultRepository;
        this.attendanceExplanationRepository = attendanceExplanationRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.attendanceManagementService = attendanceManagementService;
        this.clock = clock;
    }

    @Transactional
    public AttendanceReviewItem flagForReview(
            Long sessionId,
            AttendanceReviewFlagRequest request,
            Long actorId
    ) {
        AttendanceSession initial = attendanceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(sessionId));
        lockEmployee(initial.getEmployee().getId());
        AttendanceSession session = findSessionForUpdate(sessionId);
        if (session.getClockOutAtUtc() == null) {
            throw new AttendanceConflictException("Only a completed attendance session can be flagged for review.");
        }
        if (session.isNeedsReview()) {
            return toReviewItem(session);
        }

        String reason = requiredTrimmed(request.reason(), "A review reason is required.");
        Map<String, Object> before = sessionSnapshot(session);
        LocalDateTime now = utcNow();
        session.setNeedsReview(true);
        session.setReviewReason(reason);
        session.setUpdatedAtUtc(now);
        AttendanceSession saved = attendanceSessionRepository.saveAndFlush(session);
        auditLogService.record(
                actorId,
                "ATTENDANCE_REVIEW_FLAGGED",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                before,
                sessionSnapshot(saved),
                reason
        );
        notificationService.notifyEmployee(
                saved.getEmployee().getId(),
                "ATTENDANCE_REVIEW_REQUIRED",
                "Attendance needs review",
                "Your attendance for " + saved.getWorkday() + " needs review. " + reason,
                "ATTENDANCE_REVIEW:" + saved.getId() + ":FLAGGED:" + now
        );
        return toReviewItem(saved);
    }

    @Transactional(readOnly = true)
    public AttendanceReviewPageResponse listReviews(
            LocalDate from, LocalDate to, Pageable pageable) {
        return toReviewPage(attendanceSessionRepository
                .findByNeedsReviewTrueAndWorkdayBetween(from, to, pageable));
    }

    @Transactional(readOnly = true)
    public AttendanceReviewPageResponse listMyReviews(Long employeeId, Pageable pageable) {
        return toReviewPage(attendanceSessionRepository.findByEmployee_IdAndNeedsReviewTrue(employeeId, pageable));
    }

    @Transactional
    public AttendanceExplanationResponse submitExplanation(
            Long employeeId,
            Long sessionId,
            EmployeeExplanationRequest request
    ) {
        EmployeeAccount employee = lockEmployee(employeeId);
        AttendanceSession session = attendanceSessionRepository.findByIdAndEmployee_Id(sessionId, employeeId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(sessionId));
        session = findSessionForUpdate(sessionId);
        if (!session.getEmployee().getId().equals(employeeId)) {
            throw new AttendanceReviewNotFoundException(sessionId);
        }
        if (!session.isNeedsReview()) {
            throw new AttendanceConflictException("This attendance session is not awaiting review.");
        }

        var existingResult = attendanceDayResultRepository.findByAttendanceSession_Id(sessionId);
        AttendanceDayResult result = existingResult.isPresent()
                ? existingResult.get()
                : createReviewResult(employee, session);
        if (attendanceExplanationRepository.existsByAttendanceDayResult_IdAndDecision(
                result.getId(), AttendanceExplanationDecision.PENDING
        )) {
            throw new AttendanceConflictException("An explanation is already pending for this attendance session.");
        }
        if (existingResult.isPresent()) {
            result.setAttendanceStatus(AttendanceDayStatus.NEEDS_REVIEW);
            result.setUpdatedAtUtc(utcNow());
            result = attendanceDayResultRepository.saveAndFlush(result);
        }

        LocalDateTime now = utcNow();
        AttendanceExplanation explanation = new AttendanceExplanation();
        explanation.setAttendanceDayResult(result);
        explanation.setEmployee(employee);
        explanation.setReason(requiredTrimmed(request.reason(), "An explanation is required."));
        explanation.setSupportingNote(normalizeOptional(request.supportingNote()));
        explanation.setDecision(AttendanceExplanationDecision.PENDING);
        explanation.setCreatedAtUtc(now);
        AttendanceExplanation saved = attendanceExplanationRepository.save(explanation);
        auditLogService.record(
                employeeId,
                "ATTENDANCE_EXPLANATION_SUBMITTED",
                "ATTENDANCE_EXPLANATION",
                saved.getId() == null ? sessionId.toString() : saved.getId().toString(),
                null,
                explanationSnapshot(saved),
                saved.getReason()
        );
        return toExplanationResponse(saved);
    }

    @Transactional
    public AttendanceExplanationResponse decideExplanation(
            Long explanationId,
            AttendanceExplanationDecisionRequest request,
            Long reviewerId
    ) {
        if (request.decision() == AttendanceExplanationDecision.PENDING) {
            throw new AttendanceConflictException("A review decision must be ACCEPTED or REJECTED.");
        }
        AttendanceExplanation explanation = attendanceExplanationRepository.findByIdForUpdate(explanationId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(explanationId));
        if (explanation.getDecision() != AttendanceExplanationDecision.PENDING) {
            throw new AttendanceConflictException("This explanation has already been reviewed.");
        }
        AttendanceSession session = explanation.getAttendanceDayResult().getAttendanceSession();
        if (session == null) {
            throw new AttendanceConflictException("The explanation is not linked to an attendance session.");
        }
        lockEmployee(session.getEmployee().getId());
        session = findSessionForUpdate(session.getId());

        String reviewerReason = requiredTrimmed(request.reason(), "A review decision reason is required.");
        Map<String, Object> before = explanationSnapshot(explanation);
        LocalDateTime now = utcNow();
        explanation.setDecision(request.decision());
        explanation.setReviewer(employeeAccountRepository.getReferenceById(reviewerId));
        explanation.setReviewedAtUtc(now);
        explanation.setReviewerReason(reviewerReason);
        attendanceExplanationRepository.save(explanation);

        Map<String, Object> beforeSession = sessionSnapshot(session);
        session.setNeedsReview(false);
        session.setReviewReason(null);
        session.setUpdatedAtUtc(now);
        attendanceSessionRepository.saveAndFlush(session);
        auditLogService.record(
                reviewerId,
                "ATTENDANCE_REVIEW_DECIDED",
                "ATTENDANCE_EXPLANATION",
                explanation.getId().toString(),
                before,
                explanationSnapshot(explanation),
                reviewerReason
        );
        auditLogService.record(
                reviewerId,
                "ATTENDANCE_REVIEW_CLOSED",
                "ATTENDANCE_SESSION",
                session.getId().toString(),
                beforeSession,
                sessionSnapshot(session),
                reviewerReason
        );
        String decision = request.decision().name();
        notificationService.notifyEmployee(
                session.getEmployee().getId(),
                "ATTENDANCE_REVIEW_" + decision,
                "Attendance review completed",
                "Your attendance review for " + session.getWorkday() + " was " + decision.toLowerCase()
                        + ". " + reviewerReason,
                "ATTENDANCE_REVIEW:" + explanation.getId() + ":" + decision
        );
        return toExplanationResponse(explanation);
    }

    @Transactional
    public AttendanceResponse correct(
            Long sessionId,
            AttendanceCorrectionRequest request,
            Long actorId
    ) {
        AttendanceSession initial = attendanceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(sessionId));
        lockEmployee(initial.getEmployee().getId());
        AttendanceSession session = findSessionForUpdate(sessionId);
        if (session.getClockOutAtUtc() == null) {
            throw new AttendanceConflictException("Only a completed attendance session can be corrected.");
        }
        if (request.clockOutAtUtc() == null || request.clockInAtUtc() == null
                || !request.clockOutAtUtc().isAfter(request.clockInAtUtc())) {
            throw new AttendanceConflictException("Clock Out must occur after Clock In.");
        }

        String reason = requiredTrimmed(request.reason(), "A correction reason is required.");
                Map<String, Object> before = sessionSnapshot(session);
                LocalDateTime now = utcNow();
                session.setClockInAtUtc(request.clockInAtUtc());
                session.setClockOutAtUtc(request.clockOutAtUtc());
                session.setClockInSource(ADMIN_CORRECTION_SOURCE);
                session.setClockOutSource(ADMIN_CORRECTION_SOURCE);
                session.setCorrectedAtUtc(now);
                session.setCorrectionReason(reason);
                session.setUpdatedAtUtc(now);

                var breaks = attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(sessionId);
        for (AttendanceBreak attendanceBreak : breaks) {
            if (attendanceBreak.getEndedAtUtc() == null
                    || attendanceBreak.getStartedAtUtc().isBefore(request.clockInAtUtc())
                    || attendanceBreak.getEndedAtUtc().isAfter(request.clockOutAtUtc())) {
                throw new AttendanceConflictException(
                        "Corrected attendance times must contain every completed break interval."
                );
            }
        }

                // Recalculate and save attendance status; the original auto-close
                // marker (if any) is preserved untouched.
                var evaluation = attendanceManagementService.reevaluateAttendance(session, breaks, now);
                session.setAttendanceDayStatus(evaluation.attendanceStatus().name());
                session.setReviewReason(evaluation.reviewReason());

        AttendanceSession saved = attendanceSessionRepository.saveAndFlush(session);

        AttendanceCorrection correction = new AttendanceCorrection();
        correction.setAttendanceSession(saved);
        correction.setCorrectedBy(employeeAccountRepository.getReferenceById(actorId));
        correction.setReason(reason);
        correction.setBeforeValues(before);
        correction.setAfterValues(sessionSnapshot(saved));
        correction.setCorrectedAtUtc(now);
        AttendanceCorrection savedCorrection = attendanceCorrectionRepository.save(correction);
        notificationService.notifyEmployee(
                saved.getEmployee().getId(),
                "ATTENDANCE",
                "Attendance changed",
                "An admin changed your attendance for " + saved.getWorkday() + ". Reason: " + reason,
                "ATTENDANCE_CHANGED:" + saved.getId() + ":" + savedCorrection.getId()
        );
        auditLogService.record(
                actorId,
                "ATTENDANCE_CORRECTED",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                before,
                sessionSnapshot(saved),
                reason
        );

        return attendanceManagementService.adminResponse(saved.getId());
    }

    private AttendanceDayResult createReviewResult(EmployeeAccount employee, AttendanceSession session) {
        AttendanceDayResult result = new AttendanceDayResult();
        result.setEmployee(employee);
        result.setWorkday(session.getWorkday());
        result.setAttendanceSession(session);
        result.setAttendanceStatus(AttendanceDayStatus.NEEDS_REVIEW);
        result.setSystemGenerated(false);
        result.setPolicyVersion(null);
        result.setEvaluatedAtUtc(null);
        result.setUpdatedAtUtc(utcNow());
        return attendanceDayResultRepository.saveAndFlush(result);
    }

    private EmployeeAccount lockEmployee(Long employeeId) {
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (employee.getRole() != EmployeeRole.EMPLOYEE) {
            throw new EmployeeNotFoundException(employeeId);
        }
        return employee;
    }

    private AttendanceSession findSessionForUpdate(Long sessionId) {
        return attendanceSessionRepository.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(sessionId));
    }

    private AttendanceReviewPageResponse toReviewPage(Page<AttendanceSession> page) {
        return new AttendanceReviewPageResponse(
                page.getContent().stream().map(this::toReviewItem).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }

    private AttendanceReviewItem toReviewItem(AttendanceSession session) {
        EmployeeAccount employee = session.getEmployee();
        AttendanceExplanationResponse explanation = attendanceDayResultRepository
                .findByAttendanceSession_Id(session.getId())
                .flatMap(result -> attendanceExplanationRepository
                        .findFirstByAttendanceDayResult_IdOrderByCreatedAtUtcDesc(result.getId()))
                .map(this::toExplanationResponse)
                .orElse(null);
        return new AttendanceReviewItem(
                session.getId(),
                employee.getId(),
                employee.getFirstName() + " " + employee.getLastName(),
                employee.getEmployeeCode(),
                session.getWorkday(),
                session.getClockInAtUtc(),
                session.getClockOutAtUtc(),
                session.getReviewReason(),
                explanation
        );
    }

    private AttendanceExplanationResponse toExplanationResponse(AttendanceExplanation explanation) {
        AttendanceSession session = explanation.getAttendanceDayResult().getAttendanceSession();
        return new AttendanceExplanationResponse(
                explanation.getId(),
                session == null ? null : session.getId(),
                explanation.getAttendanceDayResult().getWorkday(),
                explanation.getReason(),
                explanation.getSupportingNote(),
                explanation.getDecision(),
                explanation.getReviewerReason(),
                explanation.getCreatedAtUtc(),
                explanation.getReviewedAtUtc()
        );
    }

    private Map<String, Object> sessionSnapshot(AttendanceSession session) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("employeeId", session.getEmployee().getId());
        values.put("workday", session.getWorkday());
        values.put("clockInAtUtc", session.getClockInAtUtc());
        values.put("clockOutAtUtc", session.getClockOutAtUtc());
        values.put("clockInSource", session.getClockInSource());
        values.put("clockOutSource", session.getClockOutSource());
            values.put("autoClosedAtUtc", session.getAutoClosedAtUtc());
            values.put("autoClosePolicyVersion", session.getAutoClosePolicyVersion());
        values.put("needsReview", session.isNeedsReview());
        values.put("reviewReason", session.getReviewReason());
            values.put("attendanceDayStatus", session.getAttendanceDayStatus());
            values.put("correctedAtUtc", session.getCorrectedAtUtc());
            values.put("correctionReason", session.getCorrectionReason());
        return values;
    }

    private Map<String, Object> explanationSnapshot(AttendanceExplanation explanation) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("attendanceDayResultId", explanation.getAttendanceDayResult().getId());
        values.put("employeeId", explanation.getEmployee().getId());
        values.put("reason", explanation.getReason());
        values.put("supportingNote", explanation.getSupportingNote());
        values.put("decision", explanation.getDecision().name());
        values.put("reviewerReason", explanation.getReviewerReason());
        return values;
    }

    private String requiredTrimmed(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new AttendanceConflictException(message);
        }
        return value.trim();
    }

    private String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
