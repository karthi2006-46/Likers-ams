package com.likers.ams.task.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.task.TaskAssignmentStatus;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/employee/tasks")
@PreAuthorize("hasRole('EMPLOYEE')")
public class EmployeeTaskController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ASSIGNMENT_SORT_FIELDS = Set.of(
            "scheduledFor",
            "status",
            "assignedAtUtc",
            "updatedAtUtc"
    );

    private final TaskManagementService taskManagementService;
    private final TaskExtensionService taskExtensionService;

    public EmployeeTaskController(
            TaskManagementService taskManagementService,
            TaskExtensionService taskExtensionService
    ) {
        this.taskManagementService = taskManagementService;
        this.taskExtensionService = taskExtensionService;
    }

    /** Self-service completed task history: admin-completed assignments of the caller only. */
    @GetMapping("/completed")
    public TaskPageResponse<EmployeeCompletedTaskResponse> myCompletedTasks(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(defaultValue = "DAILY") AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return taskManagementService.employeeCompletedTasks(
                employee.getEmployeeId(), period, date, pageable);
    }

    /** Self-service completed task details; 404 for assignments not owned or not completed. */
    @GetMapping("/completed/{assignmentId}")
    public EmployeeCompletedTaskDetailsResponse myCompletedTaskDetails(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return taskManagementService.employeeCompletedTaskDetails(
                employee.getEmployeeId(), assignmentId);
    }

    @GetMapping("/assignments")
    public TaskAssignmentPageResponse myAssignments(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(defaultValue = "IN_PROGRESS") TaskAssignmentTab tab,
            @RequestParam(defaultValue = "DAILY") AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PageableDefault(size = 20, sort = "scheduledFor") Pageable pageable
    ) {
        return taskManagementService.myAssignments(
                employee.getEmployeeId(),
                tab,
                period,
                date,
                bounded(pageable)
        );
    }

    @PatchMapping("/assignments/{assignmentId}/status")
    public TaskAssignmentResponse changeStatus(
            @PathVariable Long assignmentId,
            @Valid @RequestBody TaskStatusRequest request,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return taskManagementService.changeStatus(
                assignmentId,
                request.status(),
                employee.getEmployeeId(),
                employee.getRole()
        );
    }

    @PostMapping("/assignments/{assignmentId}/comments")
    public TaskCommentResponse addComment(
            @PathVariable Long assignmentId,
            @Valid @RequestBody TaskCommentRequest request,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return taskManagementService.addComment(
                assignmentId,
                request.commentText(),
                employee.getEmployeeId(),
                employee.getRole()
        );
    }

    @GetMapping("/assignments/{assignmentId}/comments")
    public TaskPageResponse<TaskCommentResponse> comments(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AccountPrincipal employee,
            @PageableDefault(size = 20, sort = "createdAtUtc", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        return taskManagementService.comments(
                assignmentId,
                employee.getEmployeeId(),
                employee.getRole(),
                bounded(pageable, Set.of("createdAtUtc"))
        );
    }

    @GetMapping("/assignments/{assignmentId}/timers")
    public TaskPageResponse<TaskTimerResponse> timers(
            @PathVariable Long assignmentId,
            @AuthenticationPrincipal AccountPrincipal employee,
            @PageableDefault(size = 20, sort = "startedAtUtc", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        return taskManagementService.timers(
                assignmentId,
                employee.getEmployeeId(),
                employee.getRole(),
                bounded(pageable, Set.of("startedAtUtc"))
        );
    }

    private Pageable bounded(Pageable pageable) {
        return bounded(pageable, ASSIGNMENT_SORT_FIELDS);
    }

    @PostMapping("/assignments/{assignmentId}/extension-requests")
    public TaskExtensionResponse requestExtension(
            @PathVariable Long assignmentId,
            @Valid @RequestBody TaskExtensionSubmission request,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return taskExtensionService.request(employee.getEmployeeId(), assignmentId, request);
    }

    @GetMapping("/extension-requests")
    public org.springframework.data.domain.Page<TaskExtensionResponse> myExtensionRequests(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return taskExtensionService.myRequests(
                employee.getEmployeeId(),
                PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), MAX_PAGE_SIZE))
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
}
