package com.likers.ams.attendance;

import com.likers.ams.attendance.api.CorrectionDecisionRequest;
import com.likers.ams.attendance.api.CorrectionRequestResponse;
import com.likers.ams.attendance.api.CorrectionRequestSubmission;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Policy 4.9 correction workflow: employees request, admins decide, original
 * values are preserved in attendance_correction, and an approved request is
 * recalculated through the shared attendance service. Nobody can approve their
 * own request.
 */
@Service
public class AttendanceCorrectionRequestService {
    private static final String ADMIN_CORRECTION_SOURCE = "ADMIN_CORRECTION";

    private final AttendanceCorrectionRequestRepository requestRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final AttendanceCorrectionRepository attendanceCorrectionRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AttendanceManagementService attendanceManagementService;
    private final AttendanceCalendarService calendarService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final Clock clock;

    public AttendanceCorrectionRequestService(
            AttendanceCorrectionRequestRepository requestRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            AttendanceCorrectionRepository attendanceCorrectionRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AttendanceManagementService attendanceManagementService,
            AttendanceCalendarService calendarService,
            AuditLogService auditLogService,
            NotificationService notificationService,
            Clock clock
    ) {
        this.requestRepository = requestRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.attendanceCorrectionRepository = attendanceCorrectionRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.attendanceManagementService = attendanceManagementService;
        this.calendarService = calendarService;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    @Transactional
    public CorrectionRequestResponse submit(
            Long employeeId,
            Long sessionId,
            CorrectionRequestSubmission submission
    ) {
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (employee.getRole() != EmployeeRole.EMPLOYEE || !employee.isActive()) {
            throw new EmployeeNotFoundException(employeeId);
        }
        AttendanceSession session = attendanceSessionRepository.findByIdAndEmployee_Id(sessionId, employeeId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(sessionId));
        validateSubmission(submission, session, employeeId);
        if (requestRepository.existsByAttendanceSession_IdAndStatus(
                sessionId, CorrectionRequestStatus.PENDING)) {
            throw new AttendanceConflictException(
                    "A correction request is already pending for this attendance session.");
        }

        LocalDateTime now = utcNow();
        AttendanceCorrectionRequest request = new AttendanceCorrectionRequest();
        request.setEmployee(employee);
        request.setAttendanceSession(session);
        request.setCorrectionType(submission.type());
        request.setStatus(CorrectionRequestStatus.PENDING);
        request.setReason(submission.reason().trim());
        request.setRequestedClockInAtUtc(submission.requestedClockInAtUtc());
        request.setRequestedClockOutAtUtc(submission.requestedClockOutAtUtc());
        request.setRequestedWorkday(submission.requestedWorkday());
        request.setBreakId(submission.breakId());
        request.setRequestedBreakStartedAtUtc(submission.requestedBreakStartedAtUtc());
        request.setRequestedBreakEndedAtUtc(submission.requestedBreakEndedAtUtc());
        request.setRequestedAtUtc(now);
        request.setUpdatedAtUtc(now);
        AttendanceCorrectionRequest saved = requestRepository.saveAndFlush(request);

        auditLogService.record(
                employeeId,
                "ATTENDANCE_CORRECTION_REQUESTED",
                "ATTENDANCE_CORRECTION_REQUEST",
                saved.getId().toString(),
                null,
                snapshot(saved),
                saved.getReason()
        );
        for (EmployeeAccount admin : employeeAccountRepository
                .findByRoleAndActiveTrue(EmployeeRole.ADMIN, org.springframework.data.domain.PageRequest.of(0, 100))
                .getContent()) {
            notificationService.notifyEmployee(
                    admin.getId(),
                    "ATTENDANCE",
                    "Correction requested",
                    "A correction was requested for attendance on " + session.getWorkday() + ".",
                    "CORRECTION_SUBMITTED:" + saved.getId()
            );
        }
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public Page<CorrectionRequestResponse> myRequests(Long employeeId, Pageable pageable) {
        return requestRepository.findByEmployee_IdOrderByRequestedAtUtcDesc(employeeId, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<CorrectionRequestResponse> adminList(
            LocalDateTime fromUtc,
            LocalDateTime toUtcExclusive,
            Pageable pageable
    ) {
        return requestRepository.findAdminInRange(fromUtc, toUtcExclusive, pageable)
                .map(this::toResponse);
    }

    private CorrectionRequestResponse toResponse(AttendanceCorrectionRequest request) {
        AttendanceBreak originalBreak = request.getBreakId() == null
                ? null
                : attendanceBreakRepository.findById(request.getBreakId()).orElse(null);
        return CorrectionRequestResponse.from(request, originalBreak);
    }

    @Transactional
    public CorrectionRequestResponse cancel(Long employeeId, Long requestId) {
        AttendanceCorrectionRequest request = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(requestId));
        if (!request.getEmployee().getId().equals(employeeId)) {
            throw new AttendanceReviewNotFoundException(requestId);
        }
        if (request.getStatus() != CorrectionRequestStatus.PENDING) {
            throw new AttendanceConflictException("Only a pending correction request can be cancelled.");
        }
        request.setStatus(CorrectionRequestStatus.CANCELLED);
        request.setUpdatedAtUtc(utcNow());
        AttendanceCorrectionRequest saved = requestRepository.save(request);
        auditLogService.record(
                employeeId,
                "ATTENDANCE_CORRECTION_CANCELLED",
                "ATTENDANCE_CORRECTION_REQUEST",
                saved.getId().toString(),
                Map.of("status", CorrectionRequestStatus.PENDING),
                Map.of("status", CorrectionRequestStatus.CANCELLED)
        );
        return toResponse(saved);
    }

    @Transactional
    public CorrectionRequestResponse decide(
            Long adminId,
            Long requestId,
            CorrectionDecisionRequest decision
    ) {
        AttendanceCorrectionRequest request = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(requestId));
        if (request.getStatus() != CorrectionRequestStatus.PENDING) {
            throw new AttendanceConflictException("This correction request has already been decided.");
        }
        if (decision.decision() != CorrectionRequestStatus.APPROVED
                && decision.decision() != CorrectionRequestStatus.REJECTED) {
            throw new AttendanceValidationException("A correction request must be APPROVED or REJECTED.");
        }
        if (request.getEmployee().getId().equals(adminId)) {
            throw new AttendanceConflictException("You cannot review your own correction request.");
        }

        LocalDateTime now = utcNow();
        String reason = decision.reason().trim();
        request.setReviewedBy(employeeAccountRepository.getReferenceById(adminId));
        request.setReviewedAtUtc(now);
        request.setReviewerReason(reason);
        request.setUpdatedAtUtc(now);

        if (decision.decision() == CorrectionRequestStatus.REJECTED) {
            request.setStatus(CorrectionRequestStatus.REJECTED);
            AttendanceCorrectionRequest saved = requestRepository.saveAndFlush(request);
            notificationService.notifyEmployee(
                    request.getEmployee().getId(),
                    "ATTENDANCE",
                    "Correction rejected",
                    "Your correction request was rejected: " + reason,
                    "CORRECTION_REJECTED:" + saved.getId()
            );
            auditLogService.record(
                    adminId,
                    "ATTENDANCE_CORRECTION_REJECTED",
                    "ATTENDANCE_CORRECTION_REQUEST",
                    saved.getId().toString(),
                    Map.of("status", CorrectionRequestStatus.PENDING),
                    Map.of("status", CorrectionRequestStatus.REJECTED, "reason", reason),
                    reason
            );
            return toResponse(saved);
        }

        Long employeeId = request.getEmployee().getId();
        employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        AttendanceSession session = attendanceSessionRepository
                .findByIdForUpdate(request.getAttendanceSession().getId())
                .orElseThrow(() -> new AttendanceReviewNotFoundException(request.getAttendanceSession().getId()));

        Map<String, Object> before = sessionSnapshot(session);
        apply(request, session);
        session.setCorrectedAtUtc(now);
        session.setCorrectionReason(reason);
        session.setUpdatedAtUtc(now);
        var breaks = attendanceBreakRepository
                .findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());
        var evaluation = attendanceManagementService.reevaluateAttendance(session, breaks, now);
        session.setAttendanceDayStatus(evaluation.attendanceStatus().name());
        AttendanceSession savedSession = attendanceSessionRepository.saveAndFlush(session);

        AttendanceCorrection correction = new AttendanceCorrection();
        correction.setAttendanceSession(savedSession);
        correction.setCorrectedBy(employeeAccountRepository.getReferenceById(adminId));
        correction.setReason(reason);
        correction.setBeforeValues(before);
        correction.setAfterValues(sessionSnapshot(savedSession));
        correction.setCorrectedAtUtc(now);
        attendanceCorrectionRepository.save(correction);

        request.setStatus(CorrectionRequestStatus.APPROVED);
        AttendanceCorrectionRequest saved = requestRepository.saveAndFlush(request);
        auditLogService.record(
                adminId,
                "ATTENDANCE_CORRECTION_APPROVED",
                "ATTENDANCE_CORRECTION_REQUEST",
                saved.getId().toString(),
                Map.of("status", CorrectionRequestStatus.PENDING),
                Map.of("status", CorrectionRequestStatus.APPROVED, "reason", reason),
                reason
        );
        notificationService.notifyEmployee(
                employeeId,
                "ATTENDANCE",
                "Correction approved",
                "Your correction request was approved: " + reason,
                "CORRECTION_APPROVED:" + saved.getId()
        );
        return toResponse(saved);
    }

    private void validateSubmission(
            CorrectionRequestSubmission submission,
            AttendanceSession session,
            Long employeeId
    ) {
        if (submission.reason() == null || submission.reason().isBlank()) {
            throw new AttendanceValidationException("A correction reason is required.");
        }
        switch (submission.type()) {
            case MISSING_CLOCK_IN, INCORRECT_CLOCK_IN -> require(
                    submission.requestedClockInAtUtc() != null,
                    "A requested clock-in time is required.");
            case MISSING_CLOCK_OUT, INCORRECT_CLOCK_OUT -> require(
                    submission.requestedClockOutAtUtc() != null,
                    "A requested clock-out time is required.");
            case INCORRECT_BREAK_START -> {
                require(submission.breakId() != null, "A break is required.");
                require(submission.requestedBreakStartedAtUtc() != null, "A requested break start is required.");
            }
            case INCORRECT_BREAK_END -> {
                require(submission.breakId() != null, "A break is required.");
                require(submission.requestedBreakEndedAtUtc() != null, "A requested break end is required.");
            }
            case INCORRECT_ATTENDANCE_DATE -> require(
                    submission.requestedWorkday() != null,
                    "A requested attendance date is required.");
        }
        if (submission.breakId() != null) {
            attendanceBreakRepository
                    .findByIdAndAttendanceSession_IdAndEmployee_Id(
                            submission.breakId(), session.getId(), employeeId)
                    .orElseThrow(() -> new AttendanceValidationException(
                            "The requested break does not belong to this attendance session."));
        }
    }

    private void apply(AttendanceCorrectionRequest request, AttendanceSession session) {
        switch (request.getCorrectionType()) {
            case MISSING_CLOCK_IN, INCORRECT_CLOCK_IN -> {
                LocalDateTime value = request.getRequestedClockInAtUtc();
                if (session.getClockOutAtUtc() != null && !value.isBefore(session.getClockOutAtUtc())) {
                    throw new AttendanceConflictException("Clock In must be before Clock Out.");
                }
                session.setClockInAtUtc(value);
                session.setClockInSource(ADMIN_CORRECTION_SOURCE);
            }
            case MISSING_CLOCK_OUT, INCORRECT_CLOCK_OUT -> {
                LocalDateTime value = request.getRequestedClockOutAtUtc();
                if (!value.isAfter(session.getClockInAtUtc())) {
                    throw new AttendanceConflictException("Clock Out must be after Clock In.");
                }
                for (AttendanceBreak attendanceBreak : attendanceBreakRepository
                        .findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId())) {
                    if (attendanceBreak.getEndedAtUtc() != null && attendanceBreak.getEndedAtUtc().isAfter(value)) {
                        throw new AttendanceConflictException(
                                "Clock Out must contain every completed break.");
                    }
                }
                session.setClockOutAtUtc(value);
                session.setClockOutSource(ADMIN_CORRECTION_SOURCE);
            }
            case INCORRECT_BREAK_START -> {
                AttendanceBreak attendanceBreak = findBreak(request);
                LocalDateTime value = request.getRequestedBreakStartedAtUtc();
                if (value.isBefore(session.getClockInAtUtc())
                        || (attendanceBreak.getEndedAtUtc() != null
                        && value.isAfter(attendanceBreak.getEndedAtUtc()))) {
                    throw new AttendanceConflictException("The break start is outside the attendance interval.");
                }
                attendanceBreak.setStartedAtUtc(value);
                attendanceBreakRepository.save(attendanceBreak);
            }
            case INCORRECT_BREAK_END -> {
                AttendanceBreak attendanceBreak = findBreak(request);
                LocalDateTime value = request.getRequestedBreakEndedAtUtc();
                LocalDateTime upperBound = session.getClockOutAtUtc() != null
                        ? session.getClockOutAtUtc()
                        : utcNow();
                if (value.isBefore(attendanceBreak.getStartedAtUtc()) || value.isAfter(upperBound)) {
                    throw new AttendanceConflictException("The break end is outside the attendance interval.");
                }
                attendanceBreak.setEndedAtUtc(value);
                attendanceBreakRepository.save(attendanceBreak);
            }
            case INCORRECT_ATTENDANCE_DATE -> {
                // FIXED allows one session per workday; FLEXIBLE allows several.
                var schedule = calendarService.scheduleFor(
                        session.getEmployee().getId(), request.getRequestedWorkday());
                if ((schedule == null || schedule.scheduleType() == ScheduleType.FIXED)
                        && attendanceSessionRepository.existsByEmployee_IdAndWorkday(
                                session.getEmployee().getId(), request.getRequestedWorkday())) {
                    throw new AttendanceConflictException(
                            "An attendance session already exists on the requested date.");
                }
                session.setWorkday(request.getRequestedWorkday());
            }
        }
    }

    private AttendanceBreak findBreak(AttendanceCorrectionRequest request) {
        return attendanceBreakRepository
                .findByIdAndAttendanceSession_IdAndEmployee_Id(
                        request.getBreakId(),
                        request.getAttendanceSession().getId(),
                        request.getEmployee().getId())
                .orElseThrow(() -> new AttendanceReviewNotFoundException(request.getBreakId()));
    }

    private void require(boolean condition, String message) {
        if (!condition) {
            throw new AttendanceValidationException(message);
        }
    }

    private Map<String, Object> snapshot(AttendanceCorrectionRequest request) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("attendanceSessionId", request.getAttendanceSession().getId());
        values.put("employeeId", request.getEmployee().getId());
        values.put("type", request.getCorrectionType().name());
        values.put("reason", request.getReason());
        values.put("requestedClockInAtUtc", request.getRequestedClockInAtUtc());
        values.put("requestedClockOutAtUtc", request.getRequestedClockOutAtUtc());
        values.put("requestedWorkday", request.getRequestedWorkday());
        values.put("breakId", request.getBreakId());
        values.put("requestedBreakStartedAtUtc", request.getRequestedBreakStartedAtUtc());
        values.put("requestedBreakEndedAtUtc", request.getRequestedBreakEndedAtUtc());
        return values;
    }

    private Map<String, Object> sessionSnapshot(AttendanceSession session) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("employeeId", session.getEmployee().getId());
        values.put("workday", session.getWorkday());
        values.put("clockInAtUtc", session.getClockInAtUtc());
        values.put("clockOutAtUtc", session.getClockOutAtUtc());
        values.put("clockInSource", session.getClockInSource());
        values.put("clockOutSource", session.getClockOutSource());
        values.put("attendanceDayStatus", session.getAttendanceDayStatus());
        values.put("correctedAtUtc", session.getCorrectedAtUtc());
        values.put("correctionReason", session.getCorrectionReason());
        return values;
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
