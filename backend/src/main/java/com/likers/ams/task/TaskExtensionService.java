package com.likers.ams.task;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.task.api.TaskExtensionDecisionRequest;
import com.likers.ams.task.api.TaskExtensionResponse;
import com.likers.ams.task.api.TaskExtensionSubmission;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Policy 5.2 extension workflow. Only the assignment owner can request, only an
 * Admin can decide, and one request per assignment may be PENDING.
 */
@Service
public class TaskExtensionService {
    private final TaskExtensionRequestRepository requestRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final String companyTimeZone;

    public TaskExtensionService(
            TaskExtensionRequestRepository requestRepository,
            TaskAssignmentRepository taskAssignmentRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            NotificationService notificationService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.requestRepository = requestRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Transactional
    public TaskExtensionResponse request(Long employeeId, Long assignmentId, TaskExtensionSubmission submission) {
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new com.likers.ams.employee.EmployeeNotFoundException(employeeId));
        if (!employee.isActive()) {
            throw new com.likers.ams.employee.EmployeeNotFoundException(employeeId);
        }
        TaskAssignment assignment = taskAssignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        if (!assignment.getEmployee().getId().equals(employeeId)) {
            throw new TaskNotFoundException(assignmentId);
        }
        if (assignment.isCompleted()) {
            throw new TaskConflictException("A completed assignment cannot request an extension.");
        }
        if (assignment.isAwaitingAdminCheck()) {
            throw new TaskConflictException(
                    "A task waiting for the admin check cannot request an extension.");
        }
        if (assignment.getStatus() == TaskAssignmentStatus.CANCELLED) {
            throw new TaskConflictException("A cancelled assignment cannot request an extension.");
        }
        LocalDate due = effectiveDueOn(assignment);
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneId.of(companyTimeZone));
        if (due == null || !today.isAfter(due)) {
            throw new TaskConflictException("An extension can only be requested after the due date has passed.");
        }
        if (requestRepository.existsByTaskAssignment_IdAndStatus(assignmentId, TaskExtensionStatus.PENDING)) {
            throw new TaskConflictException("A pending extension request already exists for this assignment.");
        }

        LocalDateTime now = utcNow();
        TaskExtensionRequest request = new TaskExtensionRequest();
        request.setTaskAssignment(assignment);
        request.setEmployee(employee);
        request.setRequestedDays(submission.requestedDays());
        request.setReason(submission.reason().trim());
        request.setStatus(TaskExtensionStatus.PENDING);
        request.setRequestedAtUtc(now);
        request.setUpdatedAtUtc(now);
        TaskExtensionRequest saved = requestRepository.saveAndFlush(request);

        auditLogService.record(
                employeeId,
                "TASK_EXTENSION_REQUESTED",
                "TASK_EXTENSION_REQUEST",
                saved.getId().toString(),
                null,
                snapshot(saved),
                saved.getReason()
        );
        for (EmployeeAccount admin : employeeAccountRepository
                .findByRoleAndActiveTrue(EmployeeRole.ADMIN, PageRequestHolder.FIRST_HUNDRED)
                .getContent()) {
            notificationService.notifyEmployee(
                    admin.getId(),
                    "TASK",
                    "Task extension requested",
                    "An employee requested a " + saved.getRequestedDays() + "-day extension for a task.",
                    "TASK_EXTENSION_REQUESTED:" + saved.getId()
            );
        }
        return TaskExtensionResponse.from(saved, due);
    }

    @Transactional(readOnly = true)
    public Page<TaskExtensionResponse> myRequests(Long employeeId, Pageable pageable) {
        return requestRepository.findByEmployee_IdOrderByRequestedAtUtcDesc(employeeId, pageable)
                .map(request -> TaskExtensionResponse.from(request, effectiveDueOn(request.getTaskAssignment())));
    }

    @Transactional(readOnly = true)
    public Page<TaskExtensionResponse> adminList(
            LocalDateTime fromUtc,
            LocalDateTime toUtcExclusive,
            Pageable pageable
    ) {
        return requestRepository.findAdminInRange(fromUtc, toUtcExclusive, pageable)
                .map(request -> TaskExtensionResponse.from(request, effectiveDueOn(request.getTaskAssignment())));
    }

    @Transactional
    public TaskExtensionResponse decide(Long adminId, Long requestId, TaskExtensionDecisionRequest decision) {
        TaskExtensionRequest request = requestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new TaskNotFoundException(requestId));
        if (request.getStatus() != TaskExtensionStatus.PENDING) {
            throw new TaskConflictException("This extension request has already been decided.");
        }
        if (decision.decision() != TaskExtensionStatus.APPROVED
                && decision.decision() != TaskExtensionStatus.REJECTED) {
            throw new TaskValidationException("An extension request must be APPROVED or REJECTED.");
        }
        if (request.getEmployee().getId().equals(adminId)) {
            throw new TaskConflictException("You cannot review your own extension request.");
        }

        TaskAssignment assignment = taskAssignmentRepository.findByIdForUpdate(
                        request.getTaskAssignment().getId())
                .orElseThrow(() -> new TaskNotFoundException(request.getTaskAssignment().getId()));
        LocalDateTime now = utcNow();
        if (decision.decision() == TaskExtensionStatus.APPROVED) {
            if (assignment.isCompleted()
                    || assignment.isAwaitingAdminCheck()
                    || assignment.getStatus() == TaskAssignmentStatus.CANCELLED) {
                throw new TaskConflictException("The assignment is already closed.");
            }
            int days = decision.approvedDays() == null ? request.getRequestedDays() : decision.approvedDays();
            if (days < 1) {
                throw new TaskValidationException("Approved days must be at least 1.");
            }
            LocalDate due = effectiveDueOn(assignment);
            LocalDate newDue = (due == null
                    ? LocalDate.ofInstant(clock.instant(), ZoneId.of(companyTimeZone))
                    : due).plusDays(days);
            assignment.setEffectiveDueOn(newDue);
            assignment.setUpdatedAtUtc(now);
            taskAssignmentRepository.saveAndFlush(assignment);
            request.setApprovedDays(days);
        }

        request.setStatus(decision.decision());
        request.setReviewedBy(employeeAccountRepository.getReferenceById(adminId));
        request.setReviewedAtUtc(now);
        request.setReviewerReason(decision.reason().trim());
        request.setUpdatedAtUtc(now);
        TaskExtensionRequest saved = requestRepository.saveAndFlush(request);

        auditLogService.record(
                adminId,
                "TASK_EXTENSION_" + decision.decision().name(),
                "TASK_EXTENSION_REQUEST",
                saved.getId().toString(),
                Map.of("status", TaskExtensionStatus.PENDING),
                Map.of("status", saved.getStatus(), "reason", saved.getReviewerReason()),
                saved.getReviewerReason()
        );
        notificationService.notifyEmployee(
                saved.getEmployee().getId(),
                "TASK",
                decision.decision() == TaskExtensionStatus.APPROVED
                        ? "Extension approved"
                        : "Extension rejected",
                "Your extension request was " + decision.decision().name().toLowerCase()
                        + ": " + saved.getReviewerReason(),
                "TASK_EXTENSION_" + decision.decision().name() + ":" + saved.getId()
        );
        return TaskExtensionResponse.from(saved, effectiveDueOn(assignment));
    }

    public LocalDate effectiveDueOn(TaskAssignment assignment) {
        return assignment.getEffectiveDueOn() != null
                ? assignment.getEffectiveDueOn()
                : assignment.getTask().getDueOn();
    }

    private Map<String, Object> snapshot(TaskExtensionRequest request) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("taskAssignmentId", request.getTaskAssignment().getId());
        values.put("employeeId", request.getEmployee().getId());
        values.put("requestedDays", request.getRequestedDays());
        values.put("reason", request.getReason());
        values.put("status", request.getStatus().name());
        return values;
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static final class PageRequestHolder {
        private static final org.springframework.data.domain.PageRequest FIRST_HUNDRED =
                org.springframework.data.domain.PageRequest.of(0, 100);
    }
}
