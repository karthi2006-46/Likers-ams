package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceReviewService;
import com.likers.ams.attendance.AttendanceResponse;
import com.likers.ams.auth.AccountPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/attendance")
@PreAuthorize("hasAuthority('ROLE_EMPLOYEE')")
public class AttendanceController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> HISTORY_SORT_FIELDS = Set.of("workday");

    private final AttendanceManagementService attendanceManagementService;
    private final AttendanceReviewService attendanceReviewService;

    public AttendanceController(
            AttendanceManagementService attendanceManagementService,
            AttendanceReviewService attendanceReviewService
    ) {
        this.attendanceManagementService = attendanceManagementService;
        this.attendanceReviewService = attendanceReviewService;
    }

    @GetMapping("/today")
    public AttendanceResponse today(@AuthenticationPrincipal AccountPrincipal employee) {
        return attendanceManagementService.today(employee.getEmployeeId());
    }

    @GetMapping("/history")
    public AttendancePageResponse history(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "workday", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        if (pageable.getSort().stream().anyMatch(order -> !HISTORY_SORT_FIELDS.contains(order.getProperty()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported attendance sort field.");
        }

        Pageable bounded = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        );
        return AttendancePageResponse.from(
                attendanceManagementService.history(employee.getEmployeeId(), from, to, bounded)
        );
    }

    @GetMapping("/reviews")
    public AttendanceReviewPageResponse myReviews(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PageableDefault(size = 20, sort = "workday", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return attendanceReviewService.listMyReviews(employee.getEmployeeId(), PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "workday")
        ));
    }

    @PostMapping("/{sessionId}/explanation")
    public AttendanceExplanationResponse submitExplanation(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PathVariable Long sessionId,
            @Valid @RequestBody EmployeeExplanationRequest request
    ) {
        return attendanceReviewService.submitExplanation(employee.getEmployeeId(), sessionId, request);
    }

    @PostMapping("/clock-in")
    public AttendanceResponse clockIn(@AuthenticationPrincipal AccountPrincipal employee) {
        return attendanceManagementService.clockIn(employee.getEmployeeId());
    }

    @PostMapping("/clock-out")
    public AttendanceResponse clockOut(@AuthenticationPrincipal AccountPrincipal employee) {
        return attendanceManagementService.clockOut(employee.getEmployeeId());
    }

    @PostMapping("/breaks/start")
    public AttendanceResponse startBreak(@AuthenticationPrincipal AccountPrincipal employee) {
        return attendanceManagementService.startBreak(employee.getEmployeeId());
    }

    @PostMapping("/breaks/{breakId}/end")
    public AttendanceResponse endBreak(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PathVariable Long breakId
    ) {
        return attendanceManagementService.endBreak(employee.getEmployeeId(), breakId);
    }
}
