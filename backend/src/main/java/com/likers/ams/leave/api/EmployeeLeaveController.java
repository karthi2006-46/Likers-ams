package com.likers.ams.leave.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.leave.LeaveManagementService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/leaves")
public class EmployeeLeaveController {
    private static final int MAX_PAGE_SIZE = 100;
    private final LeaveManagementService leaveManagementService;

    public EmployeeLeaveController(LeaveManagementService leaveManagementService) {
        this.leaveManagementService = leaveManagementService;
    }

    @GetMapping
        @PreAuthorize("hasRole('EMPLOYEE') or hasRole('ADMIN')")
    public LeavePageResponse listOwn(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "startsOn", direction = Sort.Direction.ASC)
            Pageable pageable
    ) {
        Pageable bounded = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.ASC, "startsOn")
        );
        return leaveManagementService.list(employee.getEmployeeId(), from, to, bounded);
    }
}
