package com.likers.ams.notification.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.notification.NotificationService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
public class NotificationController {
    private static final int MAX_PAGE_SIZE = 100;
    private final NotificationService notificationService;
    private final com.likers.ams.report.CompanyPeriodResolver companyPeriodResolver;

    public NotificationController(
            NotificationService notificationService,
            com.likers.ams.report.CompanyPeriodResolver companyPeriodResolver
    ) {
        this.notificationService = notificationService;
        this.companyPeriodResolver = companyPeriodResolver;
    }

    @GetMapping
    public NotificationPageResponse list(
            @AuthenticationPrincipal AccountPrincipal employee,
            @org.springframework.web.bind.annotation.RequestParam(required = false)
            com.likers.ams.report.AttendanceReportPeriod period,
            @org.springframework.web.bind.annotation.RequestParam(required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            java.time.LocalDate date,
            @org.springframework.web.bind.annotation.RequestParam(required = false) Boolean read,
            @PageableDefault(size = 20, sort = "createdAtUtc", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        Pageable bounded = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                Sort.unsorted()
        );
        var range = companyPeriodResolver.resolve(period, date);
        range.validate();
        return notificationService.list(
                employee.getEmployeeId(),
                range.fromUtcInclusive(),
                range.toUtcExclusive(),
                read,
                bounded
        );
    }

    @PatchMapping("/{notificationId}/read")
    public NotificationResponse markRead(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PathVariable Long notificationId
    ) {
        return notificationService.markRead(employee.getEmployeeId(), notificationId);
    }

    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal AccountPrincipal employee) {
        return new UnreadCountResponse(notificationService.unreadCount(employee.getEmployeeId()));
    }

    @PatchMapping("/read-all")
    public MarkAllReadResponse markAllRead(@AuthenticationPrincipal AccountPrincipal employee) {
        return new MarkAllReadResponse(notificationService.markAllRead(employee.getEmployeeId()));
    }

    @GetMapping("/preferences")
    public List<NotificationPreferenceResponse> preferences(
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return notificationService.preferences(employee.getEmployeeId());
    }

    @PutMapping("/preferences")
    public NotificationPreferenceResponse updatePreference(
            @AuthenticationPrincipal AccountPrincipal employee,
            @Valid @RequestBody NotificationPreferenceUpdateRequest request
    ) {
        return notificationService.updatePreference(
                employee.getEmployeeId(),
                request.category(),
                request.channel(),
                request.enabled()
        );
    }
}
