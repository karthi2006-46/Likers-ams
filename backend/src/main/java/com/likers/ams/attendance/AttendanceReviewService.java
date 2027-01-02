package com.likers.ams.attendance;

import com.likers.ams.attendance.api.AttendanceCorrectionRequest;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.notification.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/** Admin correction of completed attendance sessions (correction requests stay supported). */
@Service
public class AttendanceReviewService {
    private static final String ADMIN_CORRECTION_SOURCE = "ADMIN_CORRECTION";

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final AttendanceCorrectionRepository attendanceCorrectionRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final AttendanceManagementService attendanceManagementService;
    private final Clock clock;

    public AttendanceReviewService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            AttendanceCorrectionRepository attendanceCorrectionRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            NotificationService notificationService,
            AttendanceManagementService attendanceManagementService,
            Clock clock
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.attendanceCorrectionRepository = attendanceCorrectionRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.attendanceManagementService = attendanceManagementService;
        this.clock = clock;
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
        values.put("attendanceDayStatus", session.getAttendanceDayStatus());
        values.put("correctedAtUtc", session.getCorrectedAtUtc());
        values.put("correctionReason", session.getCorrectionReason());
        return values;
    }

    private String requiredTrimmed(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new AttendanceConflictException(message);
        }
        return value.trim();
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
