package com.likers.ams.employee.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.employee.EmployeeManagementService;
import com.likers.ams.notification.WelcomeEmailService;
import com.likers.ams.notification.api.WelcomeEmailStatusResponse;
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

@RestController
@RequestMapping("/api/v1/employees")
@PreAuthorize("hasRole('ADMIN')")
public class EmployeeController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "employeeCode",
            "loginId",
            "firstName",
            "lastName",
            "department",
            "designation",
            "email",
            "active",
            "createdAtUtc"
    );

    private final EmployeeManagementService employeeManagementService;
    private final WelcomeEmailService welcomeEmailService;

    public EmployeeController(
            EmployeeManagementService employeeManagementService,
            WelcomeEmailService welcomeEmailService
    ) {
        this.employeeManagementService = employeeManagementService;
        this.welcomeEmailService = welcomeEmailService;
    }

    @GetMapping
    public EmployeePageResponse list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "employeeCode") Pageable pageable
    ) {
        if (search != null && search.length() > 254) {
            throw new ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Employee search text is too long."
            );
        }
        validateSort(pageable.getSort());
        Pageable boundedPage = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        );
        return employeeManagementService.list(search, active, boundedPage);
    }

    @GetMapping("/{employeeId}")
    public EmployeeResponse get(@PathVariable Long employeeId) {
        return employeeManagementService.get(employeeId);
    }

    @PostMapping
    public ResponseEntity<EmployeeResponse> create(
            @Valid @RequestBody EmployeeCreateRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        EmployeeResponse created = employeeManagementService.create(request, actor.getEmployeeId());
        return ResponseEntity.created(URI.create("/api/v1/employees/" + created.id())).body(created);
    }

    @GetMapping("/{employeeId}/welcome-email-status")
    @PreAuthorize("hasRole('ADMIN')")
    public WelcomeEmailStatusResponse welcomeEmailStatus(@PathVariable Long employeeId) {
        return welcomeEmailService.statusFor(employeeId);
    }

    @PutMapping("/{employeeId}")
    public EmployeeResponse update(
            @PathVariable Long employeeId,
            @Valid @RequestBody EmployeeUpdateRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return employeeManagementService.update(request, employeeId, actor.getEmployeeId());
    }

    @PatchMapping("/{employeeId}/active")
    public EmployeeResponse setActive(
            @PathVariable Long employeeId,
            @Valid @RequestBody EmployeeActiveRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return employeeManagementService.setActive(employeeId, request.active(), actor.getEmployeeId());
    }

    private void validateSort(Sort sort) {
        boolean unsupportedSort = sort.stream()
                .anyMatch(order -> !SORTABLE_FIELDS.contains(order.getProperty()));
        if (unsupportedSort) {
            throw new ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "Unsupported employee sort field."
            );
        }
    }
}
