package com.likers.ams.holiday;

import com.likers.ams.attendance.AttendanceDayResultRepository;
import com.likers.ams.attendance.AttendanceDayStatus;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.holiday.api.HolidayEmployeeResponse;
import com.likers.ams.holiday.api.HolidayPageResponse;
import com.likers.ams.holiday.api.HolidayRequest;
import com.likers.ams.holiday.api.HolidayResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class HolidayManagementService {
    private final HolidayRepository holidayRepository;
    private final AttendanceDayResultRepository attendanceDayResultRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    public HolidayManagementService(
            HolidayRepository holidayRepository,
            AttendanceDayResultRepository attendanceDayResultRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            Clock clock
    ) {
        this.holidayRepository = holidayRepository;
        this.attendanceDayResultRepository = attendanceDayResultRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public HolidayPageResponse list(LocalDate fromDate, LocalDate toDate, Pageable pageable) {
        if (fromDate != null && toDate != null && toDate.isBefore(fromDate)) {
            throw new HolidayValidationException("The holiday date range is invalid.");
        }
        Page<HolidayResponse> holidays = holidayRepository.searchHolidays(fromDate, toDate, pageable)
                .map(this::toResponse);
        return new HolidayPageResponse(
                holidays.getContent(),
                holidays.getNumber(),
                holidays.getSize(),
                holidays.getTotalElements(),
                holidays.getTotalPages()
        );
    }

    @Transactional
    public HolidayResponse create(HolidayRequest request, Long actorId) {
        List<EmployeeAccount> employees = resolveScope(request);
        LocalDateTime now = utcNow();
        Holiday holiday = new Holiday();
        apply(holiday, request, employees);
        holiday.setActive(true);
        holiday.setCreatedBy(employeeAccountRepository.getReferenceById(actorId));
        holiday.setCreatedAtUtc(now);
        holiday.setUpdatedAtUtc(now);
        Holiday saved = holidayRepository.save(holiday);
        auditLogService.record(
                actorId,
                "HOLIDAY_CREATED",
                "HOLIDAY",
                saved.getId().toString(),
                null,
                snapshot(saved)
        );
        return toResponse(saved);
    }

    @Transactional
    public HolidayResponse update(Long holidayId, HolidayRequest request, Long actorId) {
        List<EmployeeAccount> employees = resolveScope(request);
        Holiday holiday = holidayRepository.findByIdForUpdate(holidayId)
                .orElseThrow(() -> new HolidayNotFoundException(holidayId));
        Map<String, Object> before = snapshot(holiday);
        apply(holiday, request, employees);
        holiday.setUpdatedAtUtc(utcNow());
        Holiday saved = holidayRepository.save(holiday);
        auditLogService.record(
                actorId,
                "HOLIDAY_UPDATED",
                "HOLIDAY",
                saved.getId().toString(),
                before,
                snapshot(saved)
        );
        return toResponse(saved);
    }

    @Transactional
    public HolidayResponse setActive(Long holidayId, boolean active, Long actorId) {
        Holiday holiday = holidayRepository.findByIdForUpdate(holidayId)
                .orElseThrow(() -> new HolidayNotFoundException(holidayId));
        if (holiday.isActive() == active) {
            return toResponse(holiday);
        }

        boolean wasActive = holiday.isActive();
        holiday.setActive(active);
        holiday.setUpdatedAtUtc(utcNow());
        Holiday saved = holidayRepository.save(holiday);
        auditLogService.record(
                actorId,
                active ? "HOLIDAY_ACTIVATED" : "HOLIDAY_DEACTIVATED",
                "HOLIDAY",
                saved.getId().toString(),
                Map.of("active", wasActive),
                Map.of("active", active)
        );
        return toResponse(saved);
    }

    /**
     * Physically deletes a holiday (and its holiday_scope rows) only when no
     * attendance day result used that holiday date; otherwise soft-deletes and
     * hides it everywhere while preserving history.
     */
    @Transactional
    public void delete(Long holidayId, Long actorId) {
        Holiday holiday = holidayRepository.findByIdForUpdate(holidayId)
                .orElseThrow(() -> new HolidayNotFoundException(holidayId));
        if (!holiday.isActive()) {
            return;
        }
        Map<String, Object> before = snapshot(holiday);
        boolean used = attendanceDayResultRepository.existsByWorkdayAndAttendanceStatus(
                holiday.getHolidayDate(), AttendanceDayStatus.HOLIDAY);
        if (used) {
            holiday.setActive(false);
            holiday.setUpdatedAtUtc(utcNow());
            Holiday saved = holidayRepository.save(holiday);
            auditLogService.record(
                    actorId,
                    "HOLIDAY_DELETED",
                    "HOLIDAY",
                    saved.getId().toString(),
                    before,
                    Map.of("active", false, "deleteType", "SOFT")
            );
        } else {
            holiday.getScopes().clear();
            holidayRepository.delete(holiday);
            auditLogService.record(
                    actorId,
                    "HOLIDAY_DELETED",
                    "HOLIDAY",
                    holidayId.toString(),
                    before,
                    Map.of("deleteType", "PHYSICAL")
            );
        }
    }

    private List<EmployeeAccount> resolveScope(HolidayRequest request) {
        if (request.name() == null || request.name().isBlank()
                || request.holidayType() == null || request.holidayType().isBlank()) {
            throw new HolidayValidationException("Holiday name and type are required.");
        }
        List<Long> employeeIds = request.employeeIds() == null ? List.of() : request.employeeIds();
        if (request.appliesGlobally() && !employeeIds.isEmpty()) {
            throw new HolidayValidationException("A global holiday cannot also have employee scopes.");
        }
        if (!request.appliesGlobally() && employeeIds.isEmpty()) {
            throw new HolidayValidationException("Choose at least one employee for a scoped holiday.");
        }
        if (employeeIds.stream().anyMatch(Objects::isNull)
                || employeeIds.stream().distinct().count() != employeeIds.size()) {
            throw new HolidayValidationException("Employee scopes must contain unique valid employee IDs.");
        }

        List<EmployeeAccount> employees = employeeAccountRepository.findAllById(employeeIds);
        if (employees.size() != employeeIds.size()
                || employees.stream().anyMatch(account -> account.getRole() != EmployeeRole.EMPLOYEE)) {
            throw new HolidayValidationException("One or more selected employees are invalid.");
        }
        return employees;
    }

    private void apply(Holiday holiday, HolidayRequest request, List<EmployeeAccount> employees) {
        holiday.setHolidayDate(request.holidayDate());
        holiday.setName(request.name().trim());
        holiday.setHolidayType(request.holidayType().trim());
        holiday.setAppliesGlobally(request.appliesGlobally());
        List<HolidayScope> scopes = new ArrayList<>();
        for (EmployeeAccount employee : employees) {
            HolidayScope scope = new HolidayScope();
            scope.setEmployee(employee);
            scopes.add(scope);
        }
        holiday.setScopes(scopes);
    }

    private HolidayResponse toResponse(Holiday holiday) {
        List<HolidayEmployeeResponse> employees = holiday.getScopes().stream()
                .map(HolidayScope::getEmployee)
                .filter(Objects::nonNull)
                .map(employee -> new HolidayEmployeeResponse(
                        employee.getId(),
                        employee.getEmployeeCode(),
                        employee.getFirstName() + " " + employee.getLastName()
                ))
                .sorted(java.util.Comparator.comparing(HolidayEmployeeResponse::employeeCode))
                .toList();
        return new HolidayResponse(
                holiday.getId(),
                holiday.getHolidayDate(),
                holiday.getName(),
                holiday.getHolidayType(),
                holiday.isAppliesGlobally(),
                holiday.isActive(),
                employees,
                holiday.getCreatedAtUtc(),
                holiday.getUpdatedAtUtc()
        );
    }

    private Map<String, Object> snapshot(Holiday holiday) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("holidayDate", holiday.getHolidayDate());
        values.put("name", holiday.getName());
        values.put("holidayType", holiday.getHolidayType());
        values.put("appliesGlobally", holiday.isAppliesGlobally());
        values.put("employeeIds", holiday.getScopes().stream()
                .map(HolidayScope::getEmployee)
                .filter(Objects::nonNull)
                .map(EmployeeAccount::getId)
                .sorted()
                .toList());
        values.put("active", holiday.isActive());
        return values;
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
