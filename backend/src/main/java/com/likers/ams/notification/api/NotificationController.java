package com.likers.ams.notification.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.notification.NotificationService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
public class NotificationController {
    private static final int MAX_PAGE_SIZE = 100;
    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public NotificationPageResponse list(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PageableDefault(size = 20, sort = "createdAtUtc", direction = Sort.Direction.DESC)
            Pageable pageable
    ) {
        Pageable bounded = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                Sort.unsorted()
        );
        return notificationService.list(employee.getEmployeeId(), bounded);
    }

    @PatchMapping("/{notificationId}/read")
    public NotificationResponse markRead(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PathVariable Long notificationId
    ) {
        return notificationService.markRead(employee.getEmployeeId(), notificationId);
    }
}
