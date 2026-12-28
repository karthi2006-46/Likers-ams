package com.likers.ams.task.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.task.TaskAssignmentTab;
import com.likers.ams.task.TaskExtensionService;
import com.likers.ams.task.TaskManagementService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/tasks")
@PreAuthorize("hasRole('ADMIN')")
public class TaskController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> TASK_SORT_FIELDS = Set.of(
            "title",
            "priority",
            "createdAtUtc",
            "updatedAtUtc",
            "dueOn"
    );
    private static final Set<String> ASSIGNMENT_SORT_FIELDS = Set.of(
            "scheduledFor",
            "status",
            "assignedAtUtc",
            "updatedAtUtc"
    );
    private static final Set<String> COMPLETED_SORT_FIELDS = Set.of(
            "completedAtUtc",
            "scheduledFor",
            "updatedAtUtc"
    );

    private final TaskManagementService taskManagementService;
    private final TaskExtensionService taskExtensionService;
    private final CompanyPeriodResolver companyPeriodResolver;

    public TaskController(
            TaskManagementService taskManagementService,
            TaskExtensionService taskExtensionService,
            CompanyPeriodResolver companyPeriodResolver
    ) {
        this.taskManagementService = taskManagementService;
        this.taskExtensionService = taskExtensionService;
        this.companyPeriodResolver = companyPeriodResolver;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public TaskPageResponse<AdminTaskResponse> list(
            @RequestParam(defaultValue = "DAILY") AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PageableDefault(size = 20, sort = "updatedAtUtc", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return taskManagementService.listTasks(period, date, bounded(pageable, TASK_SORT_FIELDS));
    }

    @PostMapping
    public ResponseEntity<AdminTaskResponse> create(
            @Valid @RequestBody TaskDefinitionRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        AdminTaskResponse created = taskManagementService.create(request, actor.getEmployeeId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{taskId}")
    public AdminTaskResponse update(
            @PathVariable Long taskId,
            @Valid @RequestBody TaskDefinitionRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return taskManagementService.update(taskId, request, actor.getEmployeeId());
    }

    @GetMapping("/completed")
    @PreAuthorize("hasRole('ADMIN')")
    public TaskPageResponse<CompletedTaskResponse> completedTasks(
            @RequestParam(defaultValue = "DAILY") AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PageableDefault(size = 20, sort = "completedAtUtc", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        return taskManagementService.completedTasks(period, date, bounded(pageable, COMPLETED_SORT_FIELDS));
    }

    @GetMapping("/tabs")
    @PreAuthorize("hasRole('ADMIN')")
    public TaskAssignmentPageResponse tabAssignments(
            @RequestParam(defaultValue = "IN_PROGRESS") TaskAssignmentTab tab,
            @RequestParam(defaultValue = "DAILY") AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PageableDefault(size = 20, sort = "scheduledFor") Pageable pageable
    ) {
        return taskManagementService.listAssignments(
                null,
                tab,
                period,
                date,
                bounded(pageable, ASSIGNMENT_SORT_FIELDS)
        );
    }

    @GetMapping("/assignments/overdue")
    public TaskPageResponse<TaskAssignmentResponse> overdueAssignments(
            @PageableDefault(size = 20, sort = "scheduledFor") Pageable pageable
    ) {
        return taskManagementService.overdueAssignments(
                bounded(pageable, ASSIGNMENT_SORT_FIELDS));
    }

    /** Legacy per-task read-only assignment history (all states, for admin drill-down). */
    @GetMapping("/{taskId}/assignments")
    @PreAuthorize("hasRole('ADMIN')")
    public TaskPageResponse<TaskAssignmentResponse> listAssignments(
            @PathVariable Long taskId,
            @PageableDefault(size = 20, sort = "scheduledFor") Pageable pageable
    ) {
        return taskManagementService.listTaskAssignments(taskId, bounded(pageable, ASSIGNMENT_SORT_FIELDS));
    }

    @PostMapping("/{taskId}/assignments")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<TaskAssignmentResponse> assign(
            @PathVariable Long taskId,
            @Valid @RequestBody TaskAssignmentRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        TaskAssignmentResponse created = taskManagementService.assign(taskId, request, actor.getEmployeeId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/assignments/{assignmentId}/complete")
    @PreAuthorize("hasRole('ADMIN')")
    public TaskAssignmentResponse completeAssignment(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return taskManagementService.completeAssignment(assignmentId, actor.getEmployeeId());
    }

    @PostMapping("/assignments/{assignmentId}/send-back")
    @PreAuthorize("hasRole('ADMIN')")
    public TaskAssignmentResponse sendBackAssignment(
            @PathVariable Long assignmentId,
            @Valid @RequestBody(required = false) TaskSendBackRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return taskManagementService.sendBackAssignment(
                assignmentId,
                request == null ? null : request.adminNote(),
                actor.getEmployeeId()
        );
    }

    @GetMapping("/assignments/{assignmentId}/comments")
    public TaskPageResponse<TaskCommentResponse> comments(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AccountPrincipal actor,
            @PageableDefault(size = 20, sort = "createdAtUtc", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        return taskManagementService.comments(
                assignmentId,
                actor.getEmployeeId(),
                actor.getRole(),
                bounded(pageable, Set.of("createdAtUtc"))
        );
    }

    @GetMapping("/assignments/{assignmentId}/timers")
    public TaskPageResponse<TaskTimerResponse> timers(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AccountPrincipal actor,
            @PageableDefault(size = 20, sort = "startedAtUtc", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        return taskManagementService.timers(
                assignmentId,
                actor.getEmployeeId(),
                actor.getRole(),
                bounded(pageable, Set.of("startedAtUtc"))
        );
    }

    private Pageable bounded(Pageable pageable, Set<String> allowedSortFields) {
        boolean unsupportedSort = pageable.getSort().stream()
                .anyMatch(order -> !allowedSortFields.contains(order.getProperty()));
        if (unsupportedSort) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported task sort field.");
        }
        return PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        );
    }

    @GetMapping("/extension-requests")
    @PreAuthorize("hasRole('ADMIN')")
    public org.springframework.data.domain.Page<TaskExtensionResponse> extensionRequests(
            @RequestParam(required = false) AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        var range = companyPeriodResolver.resolve(period, date);
        range.validate();
        return taskExtensionService.adminList(
                range.fromUtcInclusive(),
                range.toUtcExclusive(),
                PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE))
        );
    }

    @PostMapping("/extension-requests/{requestId}/decision")
    public TaskExtensionResponse decideExtension(
            @PathVariable Long requestId,
            @Valid @RequestBody TaskExtensionDecisionRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return taskExtensionService.decide(actor.getEmployeeId(), requestId, request);
    }
}
