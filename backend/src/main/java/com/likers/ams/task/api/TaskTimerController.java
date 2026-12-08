package com.likers.ams.task.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.task.TaskTimerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/task-timers")
@PreAuthorize("hasRole('EMPLOYEE')")
public class TaskTimerController {
    private final TaskTimerService taskTimerService;

    public TaskTimerController(TaskTimerService taskTimerService) {
        this.taskTimerService = taskTimerService;
    }

    @GetMapping("/active")
    public ResponseEntity<TaskTimerResponse> active(
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return taskTimerService.active(employee.getEmployeeId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping
    public ResponseEntity<TaskTimerResponse> start(
            @Valid @RequestBody TaskTimerStartRequest request,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        TaskTimerResponse started = taskTimerService.start(
                employee.getEmployeeId(),
                request.taskAssignmentId()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(started);
    }

    @PostMapping("/{timerId}/stop")
    public ResponseEntity<TaskTimerResponse> stop(
            @PathVariable Long timerId,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return ResponseEntity.ok(taskTimerService.stop(employee.getEmployeeId(), timerId));
    }
}
