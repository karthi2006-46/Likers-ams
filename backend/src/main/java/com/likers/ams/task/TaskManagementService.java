package com.likers.ams.task;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.task.api.AdminTaskResponse;
import com.likers.ams.task.api.CompletedTaskExtensionResponse;
import com.likers.ams.task.api.CompletedTaskResponse;
import com.likers.ams.task.api.EmployeeCompletedExtensionResponse;
import com.likers.ams.task.api.EmployeeCompletedTaskDetailsResponse;
import com.likers.ams.task.api.EmployeeCompletedTaskResponse;
import com.likers.ams.task.api.TaskAssignmentPageResponse;
import com.likers.ams.task.api.TaskAssignmentRequest;
import com.likers.ams.task.api.TaskAssignmentResponse;
import com.likers.ams.task.api.TaskAssignmentTabCounts;
import com.likers.ams.task.api.TaskCommentResponse;
import com.likers.ams.task.api.TaskDefinitionRequest;
import com.likers.ams.task.api.TaskPageResponse;
import com.likers.ams.task.api.TaskResponse;
import com.likers.ams.task.api.TaskTimerResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class TaskManagementService {
    private static final int MAX_DESCRIPTION_BYTES = 65_535;

    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final TaskExtensionRequestRepository taskExtensionRequestRepository;
    private final TaskCommentRepository taskCommentRepository;
    private final TaskTimerRepository taskTimerRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final com.likers.ams.notification.NotificationService notificationService;
    private final Clock clock;
    private final String companyTimeZone;
    private final CompanyPeriodResolver companyPeriodResolver;

    public TaskManagementService(
            TaskRepository taskRepository,
            TaskAssignmentRepository taskAssignmentRepository,
            TaskExtensionRequestRepository taskExtensionRequestRepository,
            TaskCommentRepository taskCommentRepository,
            TaskTimerRepository taskTimerRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            com.likers.ams.notification.NotificationService notificationService,
            Clock clock,
            @org.springframework.beans.factory.annotation.Value("${ams.company-time-zone:}") String companyTimeZone,
            CompanyPeriodResolver companyPeriodResolver
    ) {
        this.taskRepository = taskRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.taskExtensionRequestRepository = taskExtensionRequestRepository;
        this.taskCommentRepository = taskCommentRepository;
        this.taskTimerRepository = taskTimerRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
        this.companyPeriodResolver = companyPeriodResolver;
    }

    @Transactional(readOnly = true)
    public TaskPageResponse<AdminTaskResponse> listTasks(AttendanceReportPeriod period, LocalDate date, Pageable pageable) {
        CompanyPeriodResolver.ReportPeriodRange range = companyPeriodResolver.resolve(period, date);
        range.validate();
        List<Task> tasks = taskRepository.findAllByArchived(false);
        List<TaskAssignment> assignments = tasks.isEmpty()
                ? List.of()
                : taskAssignmentRepository.findByTask_IdIn(tasks.stream().map(Task::getId).toList());
        Map<Long, TaskAssignment> byTask = new LinkedHashMap<>();
        for (TaskAssignment assignment : assignments) {
            byTask.putIfAbsent(assignment.getTask().getId(), assignment);
        }
        List<AdminTaskResponse> content = tasks.stream()
                .map(task -> toAdminTaskResponse(task, byTask.get(task.getId())))
                .toList();
        int start = Math.min((int) pageable.getOffset(), content.size());
        int end = Math.min(start + pageable.getPageSize(), content.size());
        List<AdminTaskResponse> pageContent = content.subList(start, end);
        return new TaskPageResponse<>(
                pageContent,
                pageable.getPageNumber(),
                pageable.getPageSize(),
                content.size(),
                content.isEmpty() ? 0 : (content.size() + pageable.getPageSize() - 1) / pageable.getPageSize()
        );
    }

    @Transactional
    public AdminTaskResponse create(TaskDefinitionRequest request, Long actorId) {
        validateDefinition(request);
        LocalDateTime now = utcNow();
        Task task = new Task();
        applyDefinition(task, request);
        task.setArchived(false);
        task.setCreatedBy(employeeAccountRepository.getReferenceById(actorId));
        task.setCreatedAtUtc(now);
        task.setUpdatedAtUtc(now);
        Task saved = taskRepository.save(task);
        auditLogService.record(
                actorId,
                "TASK_CREATED",
                "TASK",
                saved.getId().toString(),
                null,
                taskSnapshot(saved)
        );
        return toAdminTaskResponse(saved, null);
    }

    @Transactional
    public AdminTaskResponse update(Long taskId, TaskDefinitionRequest request, Long actorId) {
        validateDefinition(request);
        Task task = taskRepository.findByIdForUpdate(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));
        if (task.isArchived() || isTaskCompleted(task)) {
            throw new TaskConflictException("A completed or archived task cannot be edited.");
        }

        Map<String, Object> before = taskSnapshot(task);
        applyDefinition(task, request);
        task.setUpdatedAtUtc(utcNow());
        Task saved = taskRepository.save(task);
        auditLogService.record(
                actorId,
                "TASK_UPDATED",
                "TASK",
                saved.getId().toString(),
                before,
                taskSnapshot(saved)
        );
        return toAdminTaskResponse(saved, null);
    }

    private boolean isTaskCompleted(Task task) {
        return taskAssignmentRepository.findByTask_Id(task.getId()).stream()
                .anyMatch(TaskAssignment::isCompleted);
    }

    @Transactional
    public TaskAssignmentResponse assign(Long taskId, TaskAssignmentRequest request, Long actorId) {
        if (request == null || request.employeeId() == null || request.scheduledFor() == null) {
            throw new TaskValidationException("An employee and scheduled date are required.");
        }
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(request.employeeId())
                .orElseThrow(() -> new EmployeeNotFoundException(request.employeeId()));
        if (employee.getRole() != EmployeeRole.EMPLOYEE) {
            throw new EmployeeNotFoundException(request.employeeId());
        }
        if (!employee.isActive()) {
            throw new TaskConflictException("An inactive employee cannot receive a task assignment.");
        }
        Task task = taskRepository.findByIdForUpdate(taskId)
                .orElseThrow(() -> new TaskNotFoundException(taskId));
        if (task.isArchived()) {
            throw new TaskConflictException("An archived task cannot receive new assignments.");
        }
        if (!taskAssignmentRepository.findByTask_Id(task.getId()).isEmpty()) {
            throw new TaskConflictException(
                    "This task already has an assignment and cannot be assigned again.");
        }
        validateScheduledDate(task, request.scheduledFor());

        LocalDateTime now = utcNow();
        TaskAssignment assignment = new TaskAssignment();
        assignment.setTask(task);
        assignment.setEmployee(employee);
        assignment.setTaskTitleSnapshot(task.getTitle());
        assignment.setScheduledFor(request.scheduledFor());
        assignment.setStatus(TaskAssignmentStatus.TODO);
        assignment.setAssignedBy(employeeAccountRepository.getReferenceById(actorId));
        assignment.setAssignedAtUtc(now);
        assignment.setUpdatedAtUtc(now);
        TaskAssignment saved = taskAssignmentRepository.save(assignment);
        auditLogService.record(
                actorId,
                "TASK_ASSIGNED",
                "TASK_ASSIGNMENT",
                saved.getId().toString(),
                null,
                assignmentSnapshot(saved)
        );
        return toAssignmentResponse(saved);
    }

    @Transactional(readOnly = true)
    public TaskPageResponse<TaskAssignmentResponse> listTaskAssignments(Long taskId, Pageable pageable) {
        if (!taskRepository.existsById(taskId)) {
            throw new TaskNotFoundException(taskId);
        }
        return TaskPageResponse.from(
                taskAssignmentRepository.findByTask_Id(taskId, pageable).map(this::toAssignmentResponse)
        );
    }
    @Transactional(readOnly = true)
    public TaskAssignmentPageResponse listAssignments(
            Long taskId,
            TaskAssignmentTab tab,
            AttendanceReportPeriod period,
            LocalDate date,
            Pageable pageable
    ) {
        // taskId is null on the admin tabs page, which means "all tasks"
        if (taskId != null && !taskRepository.existsById(taskId)) {
            throw new TaskNotFoundException(taskId);
        }
        return assignmentTabPage(null, taskId, tab, period, date, pageable);
    }

    @Transactional(readOnly = true)
    public TaskAssignmentPageResponse myAssignments(
            Long employeeId,
            TaskAssignmentTab tab,
            AttendanceReportPeriod period,
            LocalDate date,
            Pageable pageable
    ) {
        return assignmentTabPage(employeeId, null, tab, period, date, pageable);
    }

    private TaskAssignmentPageResponse assignmentTabPage(
            Long employeeId,
            Long taskId,
            TaskAssignmentTab tab,
            AttendanceReportPeriod period,
            LocalDate date,
            Pageable pageable
    ) {
        TaskAssignmentTab effectiveTab = tab == null ? TaskAssignmentTab.IN_PROGRESS : tab;
        CompanyPeriodResolver.ReportPeriodRange range = companyPeriodResolver.resolve(period, date);
        range.validate();
        LocalDate today = LocalDate.ofInstant(clock.instant(), range.zone());
        LocalDateTime fromUtc = range.fromUtcInclusive();
        LocalDateTime toUtc = range.toUtcExclusive();
        Pageable stablePage = stableAssignmentSort(pageable);
        Page<TaskAssignment> page = switch (effectiveTab) {
            case IN_PROGRESS -> taskAssignmentRepository.findInProgressTab(
                    taskId, employeeId, range.to(), stablePage);
            case EXTENSION_AND_DUE -> taskAssignmentRepository.findExtensionAndDueTab(
                    taskId, employeeId, fromUtc, toUtc, today, stablePage);
            case PENDING -> taskAssignmentRepository.findPendingTab(
                    taskId, employeeId, range.to(), stablePage);
        };
        TaskAssignmentTabCounts counts = new TaskAssignmentTabCounts(
                taskAssignmentRepository.countInProgressTab(taskId, employeeId, range.to()),
                taskAssignmentRepository.countExtensionAndDueTab(taskId, employeeId, fromUtc, toUtc, today),
                taskAssignmentRepository.countPendingTab(taskId, employeeId, range.to())
        );
        return new TaskAssignmentPageResponse(
                page.getContent().stream().map(this::toAssignmentResponse).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                counts
        );
    }

    /** Always ends the sort with the assignment id so pages cannot shuffle between requests. */
    private Pageable stableAssignmentSort(Pageable pageable) {
        List<Sort.Order> orders = new ArrayList<>(pageable.getSort().toList());
        if (orders.stream().noneMatch(order -> order.getProperty().equals("id"))) {
            orders.add(Sort.Order.asc("id"));
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(orders));
    }

    @Transactional(readOnly = true)
    public TaskPageResponse<TaskAssignmentResponse> overdueAssignments(Pageable pageable) {
        java.time.LocalDate today = java.time.LocalDate.ofInstant(
                clock.instant(), java.time.ZoneId.of(companyTimeZone));
        return TaskPageResponse.from(
                taskAssignmentRepository.findOverdue(today, pageable).map(this::toAssignmentResponse)
        );
    }

    @Transactional
    public TaskAssignmentResponse changeStatus(
            Long assignmentId,
            TaskAssignmentStatus status,
            Long actorId,
            EmployeeRole actorRole
    ) {
        if (status == null) {
            throw new TaskValidationException("Task status is required.");
        }
        EmployeeAccount lockedEmployee = lockEmployeeForTask(actorId, actorRole);
        TaskAssignment assignment = taskAssignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        verifyAssignmentAccess(assignment, actorId, actorRole, lockedEmployee);
        if (assignment.isCompleted()) {
            throw new TaskConflictException("This task assignment is already completed.");
        }
        if (assignment.getStatus() == status) {
            return toAssignmentResponse(assignment);
        }
        if (status == TaskAssignmentStatus.DONE) {
            markDoneAndStopTimers(assignment, actorId);
            return toAssignmentResponse(assignment);
        }
        if (assignment.isAwaitingAdminCheck()) {
            throw new TaskConflictException(
                    "This task is waiting for the admin check. Only an admin can complete it or send it back.");
        }
        if (status == TaskAssignmentStatus.CANCELLED
                && taskTimerRepository.existsByTaskAssignment_IdAndEndedAtUtcIsNull(assignmentId)) {
            throw new TaskConflictException("Stop the active task timer before closing this assignment.");
        }

        Map<String, Object> before = assignmentSnapshot(assignment);
        assignment.setStatus(status);
        assignment.setUpdatedAtUtc(utcNow());
        TaskAssignment saved = taskAssignmentRepository.save(assignment);
        auditLogService.record(
                actorId,
                "TASK_ASSIGNMENT_STATUS_CHANGED",
                "TASK_ASSIGNMENT",
                saved.getId().toString(),
                before,
                assignmentSnapshot(saved)
        );
        return toAssignmentResponse(saved);
    }

    /**
     * Employee "Mark as done": only TODO/IN_PROGRESS assignments, any running timer is
     * stopped, and the assignment waits for the Admin check (completed_at_utc stays null).
     */
    private void markDoneAndStopTimers(TaskAssignment assignment, Long actorId) {
        TaskAssignmentStatus current = assignment.getStatus();
        if (current != TaskAssignmentStatus.TODO && current != TaskAssignmentStatus.IN_PROGRESS) {
            throw new TaskConflictException("Only a TODO or IN_PROGRESS task can be marked as done.");
        }
        LocalDateTime now = utcNow();
        stopRunningTimers(assignment, actorId, now, "TASK_TIMER_STOPPED");

        Map<String, Object> before = assignmentSnapshot(assignment);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(null);
        assignment.setCompletedBy(null);
        assignment.setUpdatedAtUtc(now);
        TaskAssignment saved = taskAssignmentRepository.save(assignment);
        auditLogService.record(
                actorId,
                "TASK_ASSIGNMENT_STATUS_CHANGED",
                "TASK_ASSIGNMENT",
                saved.getId().toString(),
                before,
                assignmentSnapshot(saved)
        );
        for (EmployeeAccount admin : employeeAccountRepository
                .findByRoleAndActiveTrue(EmployeeRole.ADMIN,
                        org.springframework.data.domain.PageRequest.of(0, 100))
                .getContent()) {
            notificationService.notifyEmployee(
                    admin.getId(),
                    "TASK",
                    "Task completed",
                    saved.getEmployee().getFirstName() + " " + saved.getEmployee().getLastName()
                            + " completed \"" + saved.getTaskTitleSnapshot() + "\".",
                    "TASK_COMPLETED:" + saved.getId()
            );
        }
    }

    /**
     * Admin "Complete" replaces Archive: any open assignment (TODO, IN_PROGRESS or
     * waiting for check) can be finalized. It stops a running timer with MANUAL reason,
     * sets server time and the authenticated admin, and is final.
     */
    @Transactional
    public TaskAssignmentResponse completeAssignment(Long assignmentId, Long adminId) {
        TaskAssignment assignment = taskAssignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        if (assignment.isCompleted()) {
            throw new TaskConflictException("This task assignment is already completed.");
        }
        TaskAssignmentStatus current = assignment.getStatus();
        if (current != TaskAssignmentStatus.TODO
                && current != TaskAssignmentStatus.IN_PROGRESS
                && !assignment.isAwaitingAdminCheck()) {
            throw new TaskConflictException("Only an open task assignment can be completed.");
        }

        LocalDateTime now = utcNow();
        stopRunningTimers(assignment, adminId, now, "TASK_TIMER_STOPPED");
        Map<String, Object> before = assignmentSnapshot(assignment);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(now);
        assignment.setCompletedBy(employeeAccountRepository.getReferenceById(adminId));
        assignment.setUpdatedAtUtc(now);
        TaskAssignment saved = taskAssignmentRepository.save(assignment);
        auditLogService.record(
                adminId,
                "TASK_ASSIGNMENT_COMPLETED",
                "TASK_ASSIGNMENT",
                saved.getId().toString(),
                before,
                assignmentSnapshot(saved)
        );
        return toAssignmentResponse(saved);
    }

    /** Read-only admin completed listing, including legacy archived tasks. */
    @Transactional(readOnly = true)
    public TaskPageResponse<CompletedTaskResponse> completedTasks(
            AttendanceReportPeriod period,
            LocalDate date,
            Pageable pageable
    ) {
        CompanyPeriodResolver.ReportPeriodRange range = companyPeriodResolver.resolve(period, date);
        range.validate();
        Page<TaskAssignment> page = taskAssignmentRepository.findCompletedInPeriod(
                range.fromUtcInclusive(), range.toUtcExclusive(), stableAssignmentSort(pageable));
        return TaskPageResponse.from(page.map(this::toCompletedTaskResponse));
    }

    /** Self-service completed history: only the caller's own admin-completed rows. */
    @Transactional(readOnly = true)
    public TaskPageResponse<EmployeeCompletedTaskResponse> employeeCompletedTasks(
            Long employeeId,
            AttendanceReportPeriod period,
            LocalDate date,
            Pageable pageable
    ) {
        CompanyPeriodResolver.ReportPeriodRange range = companyPeriodResolver.resolve(period, date);
        range.validate();
        Pageable stable = stableCompletedSort(pageable);
        Page<TaskAssignment> page = taskAssignmentRepository.findCompletedByEmployeeInPeriod(
                employeeId, range.fromUtcInclusive(), range.toUtcExclusive(), stable);
        return TaskPageResponse.from(page.map(this::toEmployeeCompletedTaskResponse));
    }

    /** Self-service details for one of the caller's own completed assignments. */
    @Transactional(readOnly = true)
    public EmployeeCompletedTaskDetailsResponse employeeCompletedTaskDetails(
            Long employeeId,
            Long assignmentId
    ) {
        TaskAssignment assignment = taskAssignmentRepository.findByIdAndEmployee_Id(assignmentId, employeeId)
                .filter(TaskAssignment::isCompleted)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        EmployeeCompletedTaskResponse row = toEmployeeCompletedTaskResponse(assignment);
        List<EmployeeCompletedTaskDetailsResponse.EmployeeTaskCommentResponse> comments =
                taskCommentRepository.findByTaskAssignment_IdOrderByCreatedAtUtcDesc(assignmentId)
                        .stream()
                        .map(comment -> new EmployeeCompletedTaskDetailsResponse.EmployeeTaskCommentResponse(
                                comment.getCommentText(),
                                comment.getCreatedAtUtc()
                        ))
                        .toList();
        List<EmployeeCompletedTaskDetailsResponse.EmployeeTaskTimerSegmentResponse> segments =
                taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(assignmentId)
                        .stream()
                        .map(timer -> new EmployeeCompletedTaskDetailsResponse.EmployeeTaskTimerSegmentResponse(
                                timer.getStartedAtUtc(),
                                timer.getEndedAtUtc(),
                                timerDuration(timer, clock.instant())
                        ))
                        .toList();
        return new EmployeeCompletedTaskDetailsResponse(row, comments, segments);
    }

    /** Always completed_at_utc DESC with assignment id DESC as a stable tiebreaker. */
    private Pageable stableCompletedSort(Pageable pageable) {
        if (pageable.getPageNumber() < 0 || pageable.getPageSize() < 1 || pageable.getPageSize() > 100) {
            throw new TaskValidationException("Invalid page or size.");
        }
        return PageRequest.of(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                Sort.by(Sort.Order.desc("completedAtUtc"), Sort.Order.desc("id"))
        );
    }

    private EmployeeCompletedTaskResponse toEmployeeCompletedTaskResponse(TaskAssignment assignment) {
        Task task = assignment.getTask();
        EmployeeAccount completedBy = assignment.getCompletedBy();
        List<EmployeeCompletedExtensionResponse> extensions = taskExtensionRequestRepository
                .findByTaskAssignment_IdOrderByRequestedAtUtcAsc(assignment.getId()).stream()
                .filter(request -> request.getEmployee().getId().equals(assignment.getEmployee().getId()))
                .map(request -> new EmployeeCompletedExtensionResponse(
                        request.getStatus(),
                        request.getReason(),
                        request.getRequestedAtUtc(),
                        request.getReviewedAtUtc(),
                        request.getReviewerReason()
                ))
                .toList();
        return new EmployeeCompletedTaskResponse(
                assignment.getId(),
                assignment.getTaskTitleSnapshot(),
                task.getDescription(),
                task.getProjectName(),
                task.getPriority(),
                task.getDueOn(),
                assignment.getCompletedAtUtc(),
                completedBy == null ? null : fullName(completedBy),
                assignment.getAdminNote(),
                totalWorkedSeconds(assignment.getId()),
                task.isArchived(),
                extensions
        );
    }

    private void stopRunningTimers(
            TaskAssignment assignment,
            Long actorId,
            LocalDateTime endedAtUtc,
            String auditAction
    ) {
        for (TaskTimer timer : taskTimerRepository
                .findByTaskAssignment_IdOrderByStartedAtUtcAsc(assignment.getId())) {
            if (timer.getEndedAtUtc() != null) {
                continue;
            }
            if (!endedAtUtc.isAfter(timer.getStartedAtUtc())) {
                throw new TaskConflictException("Timer stop must occur after timer start.");
            }
            Map<String, Object> timerBefore = timerSnapshot(timer);
            timer.setEndedAtUtc(endedAtUtc);
            timer.setEndReason(TaskTimerEndReason.MANUAL);
            TaskTimer savedTimer = taskTimerRepository.saveAndFlush(timer);
            auditLogService.record(
                    actorId,
                    auditAction,
                    "TASK_TIMER",
                    savedTimer.getId().toString(),
                    timerBefore,
                    timerSnapshot(savedTimer)
            );
        }
    }

    /** Admin "Send back": returns a submitted task to TODO with an optional note; timer history stays. */
    @Transactional
    public TaskAssignmentResponse sendBackAssignment(Long assignmentId, String adminNote, Long adminId) {
        TaskAssignment assignment = taskAssignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        requireAwaitingAdminCheck(assignment);
        if (adminNote != null && adminNote.length() > 1000) {
            throw new TaskValidationException("Admin note must contain at most 1000 characters.");
        }

        Map<String, Object> before = assignmentSnapshot(assignment);
        LocalDateTime now = utcNow();
        assignment.setStatus(TaskAssignmentStatus.TODO);
        assignment.setCompletedAtUtc(null);
        assignment.setCompletedBy(null);
        assignment.setAdminNote(adminNote == null || adminNote.isBlank() ? null : adminNote.trim());
        assignment.setUpdatedAtUtc(now);
        TaskAssignment saved = taskAssignmentRepository.save(assignment);
        auditLogService.record(
                adminId,
                "TASK_ASSIGNMENT_SENT_BACK",
                "TASK_ASSIGNMENT",
                saved.getId().toString(),
                before,
                assignmentSnapshot(saved)
        );
        return toAssignmentResponse(saved);
    }

    private void requireAwaitingAdminCheck(TaskAssignment assignment) {
        if (!assignment.isAwaitingAdminCheck()) {
            throw new TaskConflictException(
                    "Only a task waiting for the admin check can be completed or sent back.");
        }
    }

    @Transactional
    public TaskCommentResponse addComment(
            Long assignmentId,
            String commentText,
            Long actorId,
            EmployeeRole actorRole
    ) {
        if (commentText == null || commentText.isBlank() || commentText.length() > 4000) {
            throw new TaskValidationException("Comment text must contain 1 to 4000 characters.");
        }
        EmployeeAccount lockedEmployee = lockEmployeeForTask(actorId, actorRole);
        TaskAssignment assignment = taskAssignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        EmployeeAccount author = verifyAssignmentAccess(assignment, actorId, actorRole, lockedEmployee);
        LocalDateTime now = utcNow();
        TaskComment comment = new TaskComment();
        comment.setTaskAssignment(assignment);
        comment.setEmployee(author);
        comment.setCommentText(commentText.trim());
        comment.setCreatedAtUtc(now);
        TaskComment saved = taskCommentRepository.save(comment);
        auditLogService.record(
                actorId,
                "TASK_COMMENT_ADDED",
                "TASK_ASSIGNMENT",
                assignmentId.toString(),
                null,
                Map.of("commentId", saved.getId(), "createdAtUtc", now)
        );
        return toCommentResponse(saved);
    }

    @Transactional(readOnly = true)
    public TaskPageResponse<TaskCommentResponse> comments(
            Long assignmentId,
            Long actorId,
            EmployeeRole actorRole,
            Pageable pageable
    ) {
        TaskAssignment assignment = taskAssignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        verifyAssignmentAccess(assignment, actorId, actorRole, null);
        return TaskPageResponse.from(
                taskCommentRepository.findByTaskAssignment_IdOrderByCreatedAtUtcDesc(assignmentId, pageable)
                        .map(this::toCommentResponse)
        );
    }

    @Transactional(readOnly = true)
    public TaskPageResponse<TaskTimerResponse> timers(
            Long assignmentId,
            Long actorId,
            EmployeeRole actorRole,
            Pageable pageable
    ) {
        TaskAssignment assignment = taskAssignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new TaskNotFoundException(assignmentId));
        verifyAssignmentAccess(assignment, actorId, actorRole, null);
        Page<TaskTimer> page = actorRole == EmployeeRole.ADMIN
                ? taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcDesc(assignmentId, pageable)
                : taskTimerRepository.findByTaskAssignment_IdAndEmployee_IdOrderByStartedAtUtcDesc(
                        assignmentId,
                        actorId,
                        pageable
                );
        return TaskPageResponse.from(page.map(timer -> new TaskTimerResponse(
                timer.getId(),
                timer.getTaskAssignment().getId(),
                timer.getAttendanceSession().getId(),
                timer.getStartedAtUtc(),
                timer.getEndedAtUtc(),
                timer.getEndReason(),
                timer.getEndReason() == null ? null : timer.getEndReason().label(),
                timerDuration(timer, clock.instant())
        )));
    }

    private EmployeeAccount verifyAssignmentAccess(
            TaskAssignment assignment,
            Long actorId,
            EmployeeRole actorRole,
            EmployeeAccount lockedEmployee
    ) {
        if (actorRole == EmployeeRole.ADMIN) {
            return employeeAccountRepository.getReferenceById(actorId);
        }
        if (actorRole != EmployeeRole.EMPLOYEE || !assignment.getEmployee().getId().equals(actorId)) {
            throw new TaskNotFoundException(assignment.getId());
        }
        EmployeeAccount employee = lockedEmployee == null
                ? employeeAccountRepository.findById(actorId)
                        .orElseThrow(() -> new EmployeeNotFoundException(actorId))
                : lockedEmployee;
        if (employee.getRole() != EmployeeRole.EMPLOYEE || !employee.isActive()) {
            throw new EmployeeNotFoundException(actorId);
        }
        return employee;
    }

    private EmployeeAccount lockEmployeeForTask(Long actorId, EmployeeRole actorRole) {
        if (actorRole != EmployeeRole.EMPLOYEE) {
            return null;
        }
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(actorId)
                .orElseThrow(() -> new EmployeeNotFoundException(actorId));
        if (employee.getRole() != EmployeeRole.EMPLOYEE || !employee.isActive()) {
            throw new EmployeeNotFoundException(actorId);
        }
        return employee;
    }

    private void validateDefinition(TaskDefinitionRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()
                || request.title().length() > 240 || request.priority() == null || request.recurrence() == null) {
            throw new TaskValidationException("Task title, priority, and recurrence are required.");
        }
        if (request.description() != null
                && request.description().getBytes(StandardCharsets.UTF_8).length > MAX_DESCRIPTION_BYTES) {
            throw new TaskValidationException("Task description is too long.");
        }
        if (request.projectName() != null && request.projectName().length() > 160) {
            throw new TaskValidationException("Project name is too long.");
        }
        if (request.startsOn() != null && request.dueOn() != null && request.dueOn().isBefore(request.startsOn())) {
            throw new TaskValidationException("Task due date cannot be before its start date.");
        }
    }

    private void validateScheduledDate(Task task, LocalDate scheduledFor) {
        if ((task.getStartsOn() != null && scheduledFor.isBefore(task.getStartsOn()))
                || (task.getDueOn() != null && scheduledFor.isAfter(task.getDueOn()))) {
            throw new TaskValidationException("Scheduled date is outside the task date range.");
        }
    }

    private void applyDefinition(Task task, TaskDefinitionRequest request) {
        task.setTitle(request.title().trim());
        task.setDescription(request.description());
        task.setProjectName(request.projectName() == null ? null : request.projectName().trim());
        task.setPriority(request.priority());
        task.setRecurrence(request.recurrence());
        task.setStartsOn(request.startsOn());
        task.setDueOn(request.dueOn());
    }

    private AdminTaskResponse toAdminTaskResponse(Task task, TaskAssignment assignment) {
        EmployeeAccount employee = assignment == null ? null : assignment.getEmployee();
        return new AdminTaskResponse(
                task.getId(),
                task.getTitle(),
                task.getDescription(),
                task.getProjectName(),
                task.getPriority(),
                task.getRecurrence(),
                task.getStartsOn(),
                task.getDueOn(),
                task.isArchived(),
                task.getCreatedBy().getId(),
                task.getCreatedAtUtc(),
                task.getUpdatedAtUtc(),
                assignment == null ? null : assignment.getId(),
                employee == null ? null : employee.getId(),
                employee == null ? null : fullName(employee),
                employee == null ? null : employee.getEmployeeCode(),
                assignment == null ? null : assignment.getStatus().name(),
                assignment != null && assignment.isAwaitingAdminCheck(),
                assignment != null && assignment.isCompleted()
        );
    }

    private CompletedTaskResponse toCompletedTaskResponse(TaskAssignment assignment) {
        Task task = assignment.getTask();
        EmployeeAccount employee = assignment.getEmployee();
        EmployeeAccount completedBy = assignment.getCompletedBy();
        List<CompletedTaskExtensionResponse> extensions = taskExtensionRequestRepository
                .findByTaskAssignment_IdOrderByRequestedAtUtcAsc(assignment.getId()).stream()
                .map(request -> new CompletedTaskExtensionResponse(
                        request.getId(),
                        request.getStatus(),
                        request.getReason(),
                        request.getReviewerReason(),
                        request.getRequestedAtUtc(),
                        request.getReviewedAtUtc()
                ))
                .toList();
        return new CompletedTaskResponse(
                assignment.getId(),
                task.getId(),
                assignment.getTaskTitleSnapshot(),
                task.isArchived(),
                employee.getId(),
                fullName(employee),
                employee.getEmployeeCode(),
                task.getDueOn(),
                assignment.getEffectiveDueOn(),
                assignment.getCompletedAtUtc(),
                completedBy == null ? null : completedBy.getId(),
                completedBy == null ? null : fullName(completedBy),
                totalWorkedSeconds(assignment.getId()),
                assignment.getAdminNote(),
                extensions
        );
    }

    private String fullName(EmployeeAccount employee) {
        return employee.getFirstName() + " " + employee.getLastName();
    }

    private long totalWorkedSeconds(Long assignmentId) {
        return taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(assignmentId).stream()
                .mapToLong(timer -> timerDuration(timer, clock.instant()))
                .sum();
    }

    private TaskAssignmentResponse toAssignmentResponse(TaskAssignment assignment) {
        Task task = assignment.getTask();
        EmployeeAccount employee = assignment.getEmployee();
        java.time.LocalDate effectiveDue = assignment.getEffectiveDueOn() != null
                ? assignment.getEffectiveDueOn()
                : task.getDueOn();
        java.time.LocalDate today = java.time.LocalDate.ofInstant(
                clock.instant(), java.time.ZoneId.of(companyTimeZone));
        boolean overdue = effectiveDue != null
                && today.isAfter(effectiveDue)
                && assignment.getStatus() != TaskAssignmentStatus.DONE
                && assignment.getStatus() != TaskAssignmentStatus.CANCELLED;
        long totalWorkedSeconds = taskTimerRepository
                .findByTaskAssignment_IdOrderByStartedAtUtcAsc(assignment.getId()).stream()
                .mapToLong(timer -> timerDuration(timer, clock.instant()))
                .sum();
        return new TaskAssignmentResponse(
                assignment.getId(),
                task.getId(),
                assignment.getTaskTitleSnapshot(),
                task.getDescription(),
                task.getProjectName(),
                task.getPriority(),
                task.getDueOn(),
                employee.getId(),
                employee.getFirstName() + " " + employee.getLastName(),
                assignment.getScheduledFor(),
                assignment.getStatus(),
                assignment.getAssignedBy().getId(),
                assignment.getAssignedAtUtc(),
                assignment.getUpdatedAtUtc(),
                effectiveDue,
                overdue,
                totalWorkedSeconds,
                assignment.getCompletedAtUtc(),
                assignment.getCompletedBy() == null ? null : assignment.getCompletedBy().getId(),
                assignment.getAdminNote(),
                assignment.isAwaitingAdminCheck()
        );
    }

    private TaskCommentResponse toCommentResponse(TaskComment comment) {
        EmployeeAccount employee = comment.getEmployee();
        return new TaskCommentResponse(
                comment.getId(),
                comment.getTaskAssignment().getId(),
                employee.getId(),
                employee.getFirstName() + " " + employee.getLastName(),
                comment.getCommentText(),
                comment.getCreatedAtUtc()
        );
    }

    private Map<String, Object> taskSnapshot(Task task) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("title", task.getTitle());
        values.put("description", task.getDescription());
        values.put("projectName", task.getProjectName());
        values.put("priority", task.getPriority().name());
        values.put("recurrence", task.getRecurrence().name());
        values.put("startsOn", task.getStartsOn());
        values.put("dueOn", task.getDueOn());
        values.put("archived", task.isArchived());
        return values;
    }

    private Map<String, Object> assignmentSnapshot(TaskAssignment assignment) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("taskId", assignment.getTask().getId());
        values.put("taskTitleSnapshot", assignment.getTaskTitleSnapshot());
        values.put("employeeId", assignment.getEmployee().getId());
        values.put("scheduledFor", assignment.getScheduledFor());
        values.put("status", assignment.getStatus().name());
        values.put("assignedBy", assignment.getAssignedBy().getId());
        values.put("completedAtUtc", assignment.getCompletedAtUtc());
        values.put("completedBy", assignment.getCompletedBy() == null ? null : assignment.getCompletedBy().getId());
        values.put("adminNote", assignment.getAdminNote());
        return values;
    }

    private Map<String, Object> timerSnapshot(TaskTimer timer) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("taskAssignmentId",
                timer.getTaskAssignment() == null ? null : timer.getTaskAssignment().getId());
        values.put("employeeId", timer.getEmployee() == null ? null : timer.getEmployee().getId());
        values.put("startedAtUtc", timer.getStartedAtUtc());
        values.put("endedAtUtc", timer.getEndedAtUtc());
        values.put("endReason", timer.getEndReason() == null ? null : timer.getEndReason().name());
        return values;
    }

    private long timerDuration(TaskTimer timer, java.time.Instant now) {
        LocalDateTime through = timer.getEndedAtUtc() == null
                ? LocalDateTime.ofInstant(now, ZoneOffset.UTC)
                : timer.getEndedAtUtc();
        return Math.max(0, java.time.Duration.between(timer.getStartedAtUtc(), through).toSeconds());
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
