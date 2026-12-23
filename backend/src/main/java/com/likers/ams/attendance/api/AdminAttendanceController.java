package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceCorrectionRequestService;
import com.likers.ams.attendance.AttendanceReviewService;
import com.likers.ams.attendance.AttendanceResponse;
import com.likers.ams.attendance.api.CorrectionDecisionRequest;
import com.likers.ams.attendance.api.CorrectionRequestPageResponse;
import com.likers.ams.attendance.api.CorrectionRequestResponse;
import com.likers.ams.auth.AccountPrincipal;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin/attendance")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminAttendanceController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORT_FIELDS = Set.of("employeeCode", "firstName", "lastName", "department");
    private static final Set<String> REVIEW_SORT_FIELDS = Set.of("workday");

    private final AttendanceManagementService attendanceManagementService;
    private final AttendanceReviewService attendanceReviewService;
    private final AttendanceCorrectionRequestService correctionRequestService;
    private final com.likers.ams.report.CompanyPeriodResolver companyPeriodResolver;

    public AdminAttendanceController(
            AttendanceManagementService attendanceManagementService,
            AttendanceReviewService attendanceReviewService,
            AttendanceCorrectionRequestService correctionRequestService,
            com.likers.ams.report.CompanyPeriodResolver companyPeriodResolver
    ) {
        this.attendanceManagementService = attendanceManagementService;
        this.attendanceReviewService = attendanceReviewService;
        this.correctionRequestService = correctionRequestService;
        this.companyPeriodResolver = companyPeriodResolver;
    }

    @GetMapping("/team-state")
    public TeamAttendancePageResponse teamState(
            @PageableDefault(size = 20, sort = "employeeCode", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        if (pageable.getSort().stream().anyMatch(order -> !SORT_FIELDS.contains(order.getProperty()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported team-state sort field.");
        }
        return attendanceManagementService.teamState(PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        ));
    }

    @GetMapping("/review-summary")
    public AttendanceReviewSummaryResponse reviewSummary() {
        return attendanceManagementService.reviewSummary();
    }

    @GetMapping("/reviews")
    public AttendanceReviewPageResponse reviews(
            @org.springframework.web.bind.annotation.RequestParam(required = false)
            com.likers.ams.report.AttendanceReportPeriod period,
            @org.springframework.web.bind.annotation.RequestParam(required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            java.time.LocalDate date,
            @PageableDefault(size = 20, sort = "workday", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        if (pageable.getSort().stream().anyMatch(order -> !REVIEW_SORT_FIELDS.contains(order.getProperty()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported attendance review sort field.");
        }
        var range = companyPeriodResolver.resolve(period, date);
        range.validate();
        return attendanceReviewService.listReviews(range.from(), range.to(), PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        ));
    }

    @PostMapping("/sessions/{sessionId}/review")
    public AttendanceReviewItem flagForReview(
            @PathVariable Long sessionId,
            @Valid @RequestBody AttendanceReviewFlagRequest request,
            @org.springframework.security.core.annotation.AuthenticationPrincipal AccountPrincipal actor
    ) {
        return attendanceReviewService.flagForReview(sessionId, request, actor.getEmployeeId());
    }

    @PostMapping("/explanations/{explanationId}/decision")
    public AttendanceExplanationResponse decideExplanation(
            @PathVariable Long explanationId,
            @Valid @RequestBody AttendanceExplanationDecisionRequest request,
            @org.springframework.security.core.annotation.AuthenticationPrincipal AccountPrincipal actor
    ) {
        return attendanceReviewService.decideExplanation(explanationId, request, actor.getEmployeeId());
    }

    @PutMapping("/sessions/{sessionId}/correction")
    public AttendanceResponse correct(
            @PathVariable Long sessionId,
            @Valid @RequestBody AttendanceCorrectionRequest request,
            @org.springframework.security.core.annotation.AuthenticationPrincipal AccountPrincipal actor
    ) {
        return attendanceReviewService.correct(sessionId, request, actor.getEmployeeId());
    }

    @GetMapping("/corrections")
    public CorrectionRequestPageResponse correctionRequests(
            @org.springframework.web.bind.annotation.RequestParam(required = false)
            com.likers.ams.report.AttendanceReportPeriod period,
            @org.springframework.web.bind.annotation.RequestParam(required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            java.time.LocalDate date,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        Pageable bounded = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "requestedAtUtc")
        );
        var range = companyPeriodResolver.resolve(period, date);
        range.validate();
        return CorrectionRequestPageResponse.from(correctionRequestService.adminList(
                range.fromUtcInclusive(), range.toUtcExclusive(), bounded));
    }

    @PostMapping("/corrections/{requestId}/decision")
    public CorrectionRequestResponse decideCorrection(
            @PathVariable Long requestId,
            @Valid @RequestBody CorrectionDecisionRequest request,
            @org.springframework.security.core.annotation.AuthenticationPrincipal AccountPrincipal actor
    ) {
        return correctionRequestService.decide(actor.getEmployeeId(), requestId, request);
    }
}
