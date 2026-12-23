package com.likers.ams.task.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.task.TaskExtensionService;
import com.likers.ams.task.TaskManagementService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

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

    private final TaskManagementService taskManagementService;
    private final TaskExtensionService taskExtensionService;

    public TaskController(
            TaskManagementService taskManagementService,
            TaskExtensionService taskExtensionService
    ) {
        this.taskManagementService = taskManagementService;
        this.taskExtensionService = taskExtensionService;
    }

    @GetMapping
    public TaskPageResponse<TaskResponse> list(
            @RequestParam(defaultValue = "false") boolean archived,
            @PageableDefault(size = 20, sort = "updatedAtUtc", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return taskManagementService.listTasks(archived, bounded(pageable, TASK_SORT_FIELDS));
    }

    @PostMapping
    public ResponseEntity<TaskResponse> create(
            @Valid @RequestBody TaskDefinitionRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        TaskResponse created = taskManagementService.create(request, actor.getEmployeeId());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{taskId}")
    public TaskResponse update(
            @PathVariable Long taskId,
            @Valid @RequestBody TaskDefinitionRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return taskManagementService.update(taskId, request, actor.getEmployeeId());
    }

    @PatchMapping("/{taskId}/archive")
    public TaskResponse archive(
            @PathVariable Long taskId,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return taskManagementService.archive(taskId, actor.getEmployeeId());
    }

    @GetMapping("/{taskId}/assignments")
    public TaskPageResponse<TaskAssignmentResponse> listAssignments(
            @PathVariable Long taskId,
            @PageableDefault(size = 20, sort = "scheduledFor") Pageable pageable
    ) {
        return taskManagementService.listAssignments(taskId, bounded(pageable, ASSIGNMENT_SORT_FIELDS));
    }

    @GetMapping("/assignments/overdue")
    public TaskPageResponse<TaskAssignmentResponse> overdueAssignments(
            @PageableDefault(size = 20, sort = "scheduledFor") Pageable pageable
    ) {
        return taskManagementService.overdueAssignments(
                bounded(pageable, ASSIGNMENT_SORT_FIELDS));
    }

    @PostMapping("/{taskId}/assignments")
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
    public org.springframework.data.domain.Page<TaskExtensionResponse> extensionRequests(
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return taskExtensionService.adminList(PageRequest.of(
                pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE)));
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
