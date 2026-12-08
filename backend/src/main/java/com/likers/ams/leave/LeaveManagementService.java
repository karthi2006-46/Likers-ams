package com.likers.ams.leave;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.leave.api.LeavePageResponse;
import com.likers.ams.leave.api.LeaveTypeRequest;
import com.likers.ams.leave.api.LeaveTypeResponse;
import com.likers.ams.leave.api.ScheduledLeaveRequest;
import com.likers.ams.leave.api.ScheduledLeaveResponse;
import com.likers.ams.leave.api.ScheduledLeaveUpdateRequest;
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
import java.util.List;
import java.util.Map;

@Service
public class LeaveManagementService {
    private final ScheduledLeaveRepository scheduledLeaveRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final Clock clock;

    public LeaveManagementService(
            ScheduledLeaveRepository scheduledLeaveRepository,
            LeaveTypeRepository leaveTypeRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            NotificationService notificationService,
            Clock clock
    ) {
        this.scheduledLeaveRepository = scheduledLeaveRepository;
        this.leaveTypeRepository = leaveTypeRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<LeaveTypeResponse> listTypes() {
        return leaveTypeRepository.findAllByOrderByNameAsc().stream().map(this::toTypeResponse).toList();
    }

    @Transactional
    public LeaveTypeResponse createType(LeaveTypeRequest request, Long actorId) {
        String name = requiredTrimmed(request.name(), "Leave type name is required.");
        if (leaveTypeRepository.existsByNameIgnoreCase(name)) {
            throw new LeaveConflictException("A leave type with this name already exists.");
        }
        LocalDateTime now = utcNow();
        LeaveType leaveType = new LeaveType();
        leaveType.setName(name);
        leaveType.setPayTreatment(request.payTreatment());
        leaveType.setActive(true);
        leaveType.setCreatedBy(employeeAccountRepository.getReferenceById(actorId));
        leaveType.setCreatedAtUtc(now);
        leaveType.setUpdatedAtUtc(now);
        LeaveType saved = leaveTypeRepository.save(leaveType);
        auditLogService.record(
                actorId, "LEAVE_TYPE_CREATED", "LEAVE_TYPE", saved.getId().toString(),
                null, typeSnapshot(saved)
        );
        return toTypeResponse(saved);
    }

    @Transactional
    public LeaveTypeResponse updateType(Long leaveTypeId, LeaveTypeRequest request, Long actorId) {
        LeaveType leaveType = leaveTypeRepository.findByIdForUpdate(leaveTypeId)
                .orElseThrow(() -> new LeaveNotFoundException(leaveTypeId));
        String name = requiredTrimmed(request.name(), "Leave type name is required.");
        if (leaveTypeRepository.existsByNameIgnoreCaseAndIdNot(name, leaveTypeId)) {
            throw new LeaveConflictException("A leave type with this name already exists.");
        }
        Map<String, Object> before = typeSnapshot(leaveType);
        leaveType.setName(name);
        leaveType.setPayTreatment(request.payTreatment());
        leaveType.setUpdatedAtUtc(utcNow());
        LeaveType saved = leaveTypeRepository.save(leaveType);
        auditLogService.record(
                actorId, "LEAVE_TYPE_UPDATED", "LEAVE_TYPE", saved.getId().toString(),
                before, typeSnapshot(saved)
        );
        return toTypeResponse(saved);
    }

    @Transactional
    public LeaveTypeResponse setTypeActive(Long leaveTypeId, boolean active, Long actorId) {
        LeaveType leaveType = leaveTypeRepository.findByIdForUpdate(leaveTypeId)
                .orElseThrow(() -> new LeaveNotFoundException(leaveTypeId));
        if (leaveType.isActive() == active) {
            return toTypeResponse(leaveType);
        }
        Map<String, Object> before = typeSnapshot(leaveType);
        leaveType.setActive(active);
        leaveType.setUpdatedAtUtc(utcNow());
        LeaveType saved = leaveTypeRepository.save(leaveType);
        auditLogService.record(
                actorId, active ? "LEAVE_TYPE_ACTIVATED" : "LEAVE_TYPE_DEACTIVATED",
                "LEAVE_TYPE", saved.getId().toString(), before, typeSnapshot(saved)
        );
        return toTypeResponse(saved);
    }

    @Transactional
    public ScheduledLeaveResponse schedule(ScheduledLeaveRequest request, Long actorId) {
        EmployeeAccount employee = findActiveEmployeeForUpdate(request.employeeId());
        LeaveType leaveType = findActiveType(request.leaveTypeId());
        validateDateRange(request.startsOn(), request.endsOn());
        if (scheduledLeaveRepository.existsScheduledOverlap(
                employee.getId(), request.startsOn(), request.endsOn(), null
        )) {
            throw new LeaveConflictException("The selected dates overlap another scheduled leave.");
        }

        LocalDateTime now = utcNow();
        ScheduledLeave leave = new ScheduledLeave();
        leave.setEmployee(employee);
        leave.setLeaveType(leaveType);
        leave.setStartsOn(request.startsOn());
        leave.setEndsOn(request.endsOn());
        leave.setReason(requiredTrimmed(request.reason(), "Leave reason is required."));
        leave.setStatus(ScheduledLeaveStatus.SCHEDULED);
        leave.setCreatedBy(employeeAccountRepository.getReferenceById(actorId));
        leave.setCreatedAtUtc(now);
        leave.setUpdatedAtUtc(now);
        ScheduledLeave saved = scheduledLeaveRepository.save(leave);
        auditLogService.record(
                actorId, "LEAVE_SCHEDULED", "SCHEDULED_LEAVE", saved.getId().toString(),
                null, snapshot(saved)
        );
        notificationService.notifyEmployee(
                employee.getId(),
                "LEAVE_SCHEDULED",
                "Leave scheduled",
                "Your " + leaveType.getName() + " is scheduled from " + leave.getStartsOn()
                        + " through " + leave.getEndsOn() + ".",
                "LEAVE:" + saved.getId() + ":SCHEDULED"
        );
        return toResponse(saved);
    }

    @Transactional
    public ScheduledLeaveResponse update(Long leaveId, ScheduledLeaveUpdateRequest request, Long actorId) {
        ScheduledLeave leave = findScheduledLeaveForUpdate(leaveId);
        EmployeeAccount employee = findEmployeeForUpdate(leave.getEmployee().getId());
        LeaveType leaveType = findTypeForScheduledLeave(request.leaveTypeId(), leave.getLeaveType().getId());
        validateDateRange(request.startsOn(), request.endsOn());
        if (scheduledLeaveRepository.existsScheduledOverlap(
                employee.getId(), request.startsOn(), request.endsOn(), leaveId
        )) {
            throw new LeaveConflictException("The selected dates overlap another scheduled leave.");
        }
        Map<String, Object> before = snapshot(leave);
        leave.setLeaveType(leaveType);
        leave.setStartsOn(request.startsOn());
        leave.setEndsOn(request.endsOn());
        leave.setReason(requiredTrimmed(request.reason(), "Leave reason is required."));
        leave.setUpdatedAtUtc(utcNow());
        ScheduledLeave saved = scheduledLeaveRepository.save(leave);
        auditLogService.record(
                actorId, "LEAVE_UPDATED", "SCHEDULED_LEAVE", saved.getId().toString(),
                before, snapshot(saved)
        );
        notificationService.notifyEmployee(
                employee.getId(),
                "LEAVE_UPDATED",
                "Scheduled leave updated",
                "Your " + leaveType.getName() + " dates are now " + leave.getStartsOn()
                        + " through " + leave.getEndsOn() + ".",
                "LEAVE:" + saved.getId() + ":UPDATED:" + saved.getUpdatedAtUtc()
        );
        return toResponse(saved);
    }

    @Transactional
    public ScheduledLeaveResponse cancel(Long leaveId, String reason, Long actorId) {
        ScheduledLeave leave = findLeaveForUpdate(leaveId);
        if (leave.getStatus() == ScheduledLeaveStatus.CANCELLED) {
            return toResponse(leave);
        }
        String cancellationReason = requiredTrimmed(reason, "Cancellation reason is required.");
        Map<String, Object> before = snapshot(leave);
        LocalDateTime now = utcNow();
        leave.setStatus(ScheduledLeaveStatus.CANCELLED);
        leave.setCancelledBy(employeeAccountRepository.getReferenceById(actorId));
        leave.setCancelledAtUtc(now);
        leave.setCancellationReason(cancellationReason);
        leave.setUpdatedAtUtc(now);
        ScheduledLeave saved = scheduledLeaveRepository.save(leave);
        auditLogService.record(
                actorId, "LEAVE_CANCELLED", "SCHEDULED_LEAVE", saved.getId().toString(),
                before, snapshot(saved)
        );
        notificationService.notifyEmployee(
                saved.getEmployee().getId(),
                "LEAVE_CANCELLED",
                "Scheduled leave cancelled",
                "Your scheduled leave from " + leave.getStartsOn() + " through " + leave.getEndsOn()
                        + " was cancelled. Reason: " + cancellationReason,
                "LEAVE:" + saved.getId() + ":CANCELLED"
        );
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public LeavePageResponse list(Long employeeId, LocalDate fromDate, LocalDate toDate, Pageable pageable) {
        validateOptionalDateRange(fromDate, toDate);
        Page<ScheduledLeave> leaves = scheduledLeaveRepository.search(employeeId, fromDate, toDate, pageable);
        return new LeavePageResponse(
                leaves.getContent().stream().map(this::toResponse).toList(),
                leaves.getNumber(),
                leaves.getSize(),
                leaves.getTotalElements(),
                leaves.getTotalPages()
        );
    }

    private EmployeeAccount findActiveEmployeeForUpdate(Long employeeId) {
        return employeeAccountRepository.findByIdForUpdate(employeeId)
                .filter(account -> account.getRole() == EmployeeRole.EMPLOYEE && account.isActive())
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
    }

    private EmployeeAccount findEmployeeForUpdate(Long employeeId) {
        return employeeAccountRepository.findByIdForUpdate(employeeId)
                .filter(account -> account.getRole() == EmployeeRole.EMPLOYEE)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
    }

    private LeaveType findActiveType(Long leaveTypeId) {
        return leaveTypeRepository.findById(leaveTypeId)
                .filter(LeaveType::isActive)
                .orElseThrow(() -> new LeaveValidationException("The selected leave type is unavailable."));
    }

    private LeaveType findTypeForScheduledLeave(Long leaveTypeId, Long existingLeaveTypeId) {
        if (existingLeaveTypeId.equals(leaveTypeId)) {
            return leaveTypeRepository.findById(leaveTypeId)
                    .orElseThrow(() -> new LeaveValidationException("The selected leave type is unavailable."));
        }
        return findActiveType(leaveTypeId);
    }

    private ScheduledLeave findScheduledLeaveForUpdate(Long leaveId) {
        ScheduledLeave leave = findLeaveForUpdate(leaveId);
        if (leave.getStatus() != ScheduledLeaveStatus.SCHEDULED) {
            throw new LeaveConflictException("Only scheduled leave can be changed.");
        }
        return leave;
    }

    private ScheduledLeave findLeaveForUpdate(Long leaveId) {
        return scheduledLeaveRepository.findByIdForUpdate(leaveId)
                .orElseThrow(() -> new LeaveNotFoundException(leaveId));
    }

    private void validateDateRange(LocalDate startsOn, LocalDate endsOn) {
        if (startsOn == null || endsOn == null || endsOn.isBefore(startsOn)) {
            throw new LeaveValidationException("Leave end date must be on or after its start date.");
        }
    }

    private void validateOptionalDateRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new LeaveValidationException("The end date must not be before the start date.");
        }
    }

    private String requiredTrimmed(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new LeaveValidationException(message);
        }
        return value.trim();
    }

    private Map<String, Object> snapshot(LeaveType leaveType) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", leaveType.getName());
        values.put("payTreatment", leaveType.getPayTreatment().name());
        values.put("active", leaveType.isActive());
        return values;
    }

    private Map<String, Object> snapshot(ScheduledLeave leave) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("employeeId", leave.getEmployee().getId());
        values.put("leaveTypeId", leave.getLeaveType().getId());
        values.put("startsOn", leave.getStartsOn().toString());
        values.put("endsOn", leave.getEndsOn().toString());
        values.put("reason", leave.getReason());
        values.put("status", leave.getStatus().name());
        values.put("cancellationReason", leave.getCancellationReason());
        return values;
    }

    private Map<String, Object> typeSnapshot(LeaveType leaveType) {
        return snapshot(leaveType);
    }

    private LeaveTypeResponse toTypeResponse(LeaveType leaveType) {
        return new LeaveTypeResponse(
                leaveType.getId(), leaveType.getName(), leaveType.getPayTreatment(), leaveType.isActive()
        );
    }

    private ScheduledLeaveResponse toResponse(ScheduledLeave leave) {
        EmployeeAccount employee = leave.getEmployee();
        return new ScheduledLeaveResponse(
                leave.getId(),
                employee.getId(),
                employee.getFirstName() + " " + employee.getLastName(),
                leave.getLeaveType().getId(),
                leave.getLeaveType().getName(),
                leave.getLeaveType().getPayTreatment(),
                leave.getStartsOn(),
                leave.getEndsOn(),
                leave.getReason(),
                leave.getStatus(),
                leave.getCancellationReason(),
                leave.getCreatedAtUtc(),
                leave.getUpdatedAtUtc()
        );
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
