package com.likers.ams.leave.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.leave.LeaveManagementService;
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

import java.time.LocalDate;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminLeaveController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORT_FIELDS = Set.of("startsOn", "endsOn", "createdAtUtc", "updatedAtUtc");
    private final LeaveManagementService leaveManagementService;

    public AdminLeaveController(LeaveManagementService leaveManagementService) {
        this.leaveManagementService = leaveManagementService;
    }

    @GetMapping("/leave-types")
    public java.util.List<LeaveTypeResponse> listTypes() {
        return leaveManagementService.listTypes();
    }

    @PostMapping("/leave-types")
    public ResponseEntity<LeaveTypeResponse> createType(
            @Valid @RequestBody LeaveTypeRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(leaveManagementService.createType(request, actor.getEmployeeId()));
    }

    @PutMapping("/leave-types/{leaveTypeId}")
    public LeaveTypeResponse updateType(
            @PathVariable Long leaveTypeId,
            @Valid @RequestBody LeaveTypeRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return leaveManagementService.updateType(leaveTypeId, request, actor.getEmployeeId());
    }

    @PatchMapping("/leave-types/{leaveTypeId}/active")
    public LeaveTypeResponse setTypeActive(
            @PathVariable Long leaveTypeId,
            @Valid @RequestBody LeaveTypeActiveRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return leaveManagementService.setTypeActive(leaveTypeId, request.active(), actor.getEmployeeId());
    }

    @GetMapping("/leaves")
    public LeavePageResponse listLeaves(
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "startsOn", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        validateSort(pageable.getSort());
        return leaveManagementService.list(employeeId, from, to, bounded(pageable));
    }

    @PostMapping("/leaves")
    public ResponseEntity<ScheduledLeaveResponse> schedule(
            @Valid @RequestBody ScheduledLeaveRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(leaveManagementService.schedule(request, actor.getEmployeeId()));
    }

    @PutMapping("/leaves/{leaveId}")
    public ScheduledLeaveResponse update(
            @PathVariable Long leaveId,
            @Valid @RequestBody ScheduledLeaveUpdateRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return leaveManagementService.update(leaveId, request, actor.getEmployeeId());
    }

    @PostMapping("/leaves/{leaveId}/cancel")
    public ScheduledLeaveResponse cancel(
            @PathVariable Long leaveId,
            @Valid @RequestBody LeaveCancellationRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return leaveManagementService.cancel(leaveId, request.reason(), actor.getEmployeeId());
    }

    private Pageable bounded(Pageable pageable) {
        return PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        );
    }

    private void validateSort(Sort sort) {
        if (sort.stream().anyMatch(order -> !SORT_FIELDS.contains(order.getProperty()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported leave sort field.");
        }
    }
}
