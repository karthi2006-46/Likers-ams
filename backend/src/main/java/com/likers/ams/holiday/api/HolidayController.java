package com.likers.ams.holiday.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.holiday.HolidayManagementService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDate;
import java.util.Set;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/v1/holidays")
@PreAuthorize("hasRole('ADMIN')")
public class HolidayController {
    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "holidayDate",
            "name",
            "holidayType",
            "active",
            "createdAtUtc"
    );

    private final HolidayManagementService holidayManagementService;

    public HolidayController(HolidayManagementService holidayManagementService) {
        this.holidayManagementService = holidayManagementService;
    }

    @GetMapping
    public HolidayPageResponse list(
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) LocalDate fromDate,
            @RequestParam(required = false) LocalDate toDate,
            @PageableDefault(size = 20, sort = "holidayDate", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new ResponseStatusException(BAD_REQUEST, "Holiday date range is invalid.");
        }
        validateSort(pageable.getSort());
        Pageable boundedPage = PageRequest.of(
                pageable.getPageNumber(),
                Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                pageable.getSort()
        );
        return holidayManagementService.list(active, fromDate, toDate, boundedPage);
    }

    @PostMapping
    public ResponseEntity<HolidayResponse> create(
            @Valid @RequestBody HolidayRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        HolidayResponse created = holidayManagementService.create(request, actor.getEmployeeId());
        return ResponseEntity.created(URI.create("/api/v1/holidays/" + created.id())).body(created);
    }

    @PutMapping("/{holidayId}")
    public HolidayResponse update(
            @PathVariable Long holidayId,
            @Valid @RequestBody HolidayRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return holidayManagementService.update(holidayId, request, actor.getEmployeeId());
    }

    @PatchMapping("/{holidayId}/active")
    public HolidayResponse setActive(
            @PathVariable Long holidayId,
            @Valid @RequestBody HolidayActiveRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return holidayManagementService.setActive(holidayId, request.active(), actor.getEmployeeId());
    }

    @DeleteMapping("/{holidayId}")
    public ResponseEntity<Void> delete(
            @PathVariable Long holidayId,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        holidayManagementService.delete(holidayId, actor.getEmployeeId());
        return ResponseEntity.noContent().build();
    }

    private void validateSort(Sort sort) {
        if (sort.stream().anyMatch(order -> !SORTABLE_FIELDS.contains(order.getProperty()))) {
            throw new ResponseStatusException(BAD_REQUEST, "Unsupported holiday sort field.");
        }
    }
}
