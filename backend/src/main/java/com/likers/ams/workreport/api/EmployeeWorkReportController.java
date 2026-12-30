package com.likers.ams.workreport.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.workreport.EmployeeWorkReportEmailService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Email-only employee daily work report. Identity comes only from the principal. */
@RestController
@RequestMapping("/api/v1/employee/work-reports")
public class EmployeeWorkReportController {
    private final EmployeeWorkReportEmailService service;

    public EmployeeWorkReportController(EmployeeWorkReportEmailService service) {
        this.service = service;
    }

    @GetMapping("/tracked-tasks")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public TrackedTasksResponse trackedTasks(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate reportDate
    ) {
        return service.trackedTasks(employee.getEmployeeId(), reportDate);
    }

    @PostMapping("/send")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<Void> send(
            @AuthenticationPrincipal AccountPrincipal employee,
            @Valid @RequestBody EmployeeWorkReportSendRequest request
    ) {
        service.send(employee.getEmployeeId(), request);
        return ResponseEntity.noContent().build();
    }
}
