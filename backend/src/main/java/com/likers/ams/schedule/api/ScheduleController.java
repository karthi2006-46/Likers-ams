package com.likers.ams.schedule.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.schedule.ScheduleManagementService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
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

import java.net.URI;
import java.util.Set;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/v1/schedules")
public class ScheduleController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORTABLE_FIELDS = Set.of("name", "scheduleType", "active", "createdAtUtc");

    private final ScheduleManagementService scheduleManagementService;

    public ScheduleController(ScheduleManagementService scheduleManagementService) {
        this.scheduleManagementService = scheduleManagementService;
    }

    @GetMapping
        @PreAuthorize("hasRole('ADMIN')")
    public SchedulePageResponse list(
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "name") Pageable pageable
    ) {
        validateSort(pageable.getSort());
        Pageable boundedPage = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        );
        return scheduleManagementService.list(active, boundedPage);
    }

    @PostMapping
        @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ScheduleResponse> create(
            @Valid @RequestBody ScheduleDefinitionRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        ScheduleResponse created = scheduleManagementService.create(request, actor.getEmployeeId());
        return ResponseEntity.created(URI.create("/api/v1/schedules/" + created.id())).body(created);
    }

    @PutMapping("/{scheduleId}")
        @PreAuthorize("#scheduleId == authentication.principal.employeeId or hasRole('ADMIN')")
    public ScheduleResponse update(
            @PathVariable Long scheduleId,
            @Valid @RequestBody ScheduleDefinitionRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return scheduleManagementService.update(scheduleId, request, actor.getEmployeeId());
    }

    @PatchMapping("/{scheduleId}/active")
        @PreAuthorize("#scheduleId == authentication.principal.employeeId or hasRole('ADMIN')")
    public ScheduleResponse setActive(
            @PathVariable Long scheduleId,
            @Valid @RequestBody ScheduleActiveRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return scheduleManagementService.setActive(scheduleId, request.active(), actor.getEmployeeId());
    }

    @GetMapping("/{scheduleId}/assignments")
        @PreAuthorize("#scheduleId == authentication.principal.employeeId or hasRole('ADMIN')")
    public java.util.List<ScheduleAssignmentResponse> listAssignments(@PathVariable Long scheduleId) {
        return scheduleManagementService.listAssignments(scheduleId);
    }

    @PostMapping("/{scheduleId}/assignments")
        @PreAuthorize("#scheduleId == authentication.principal.employeeId or hasRole('ADMIN')")
    public ResponseEntity<ScheduleAssignmentResponse> assign(
            @PathVariable Long scheduleId,
            @Valid @RequestBody ScheduleAssignmentRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        ScheduleAssignmentResponse created = scheduleManagementService.assign(
                scheduleId,
                request.employeeId(),
                request.effectiveFrom(),
                request.effectiveTo(),
                actor.getEmployeeId()
        );
        return ResponseEntity.created(URI.create(
                "/api/v1/schedules/" + scheduleId + "/assignments"
        )).body(created);
    }

    @PatchMapping("/assignments/{assignmentId}/end-date")
        @PreAuthorize("hasRole('ADMIN')")
    public ScheduleAssignmentResponse closeAssignment(
            @PathVariable Long assignmentId,
            @Valid @RequestBody ScheduleAssignmentEndDateRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return scheduleManagementService.closeAssignment(
                assignmentId,
                request.effectiveTo(),
                actor.getEmployeeId()
        );
    }

    private void validateSort(Sort sort) {
        if (sort.stream().anyMatch(order -> !SORTABLE_FIELDS.contains(order.getProperty()))) {
            throw new ResponseStatusException(BAD_REQUEST, "Unsupported schedule sort field.");
        }
    }
}
