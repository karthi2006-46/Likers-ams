package com.likers.ams.schedule;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.schedule.api.ScheduleAssignmentResponse;
import com.likers.ams.schedule.api.ScheduleDefinitionRequest;
import com.likers.ams.schedule.api.SchedulePageResponse;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

@Service
public class ScheduleManagementService {
    private static final Logger log = LoggerFactory.getLogger(ScheduleManagementService.class);

    private final ScheduleRepository scheduleRepository;
    private final ScheduleAssignmentRepository assignmentRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final String companyTimeZone;

    public ScheduleManagementService(
            ScheduleRepository scheduleRepository,
            ScheduleAssignmentRepository assignmentRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.scheduleRepository = scheduleRepository;
        this.assignmentRepository = assignmentRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Transactional(readOnly = true)
    public SchedulePageResponse list(Pageable pageable) {
        Page<ScheduleResponse> schedules = scheduleRepository.searchSchedules(pageable)
                .map(this::toResponse);
        return new SchedulePageResponse(
                schedules.getContent(),
                schedules.getNumber(),
                schedules.getSize(),
                schedules.getTotalElements(),
                schedules.getTotalPages()
        );
    }

    @Transactional
    public ScheduleResponse create(ScheduleDefinitionRequest request, Long actorId) {
        validateDefinition(request);
        String name = request.name().trim();
        if (scheduleRepository.existsByNameIgnoreCase(name)) {
            throw new ScheduleConflictException("A schedule with this name already exists.");
        }

        LocalDateTime now = utcNow();
        Schedule schedule = new Schedule();
        applyDefinition(schedule, request, name);
        schedule.setActive(true);
        schedule.setCreatedAtUtc(now);
        schedule.setUpdatedAtUtc(now);
        Schedule saved = scheduleRepository.save(schedule);
        auditLogService.record(
                actorId,
                "SCHEDULE_CREATED",
                "SCHEDULE",
                saved.getId().toString(),
                null,
                snapshot(saved)
        );
        return toResponse(saved);
    }

    @Transactional
    public ScheduleResponse update(Long scheduleId, ScheduleDefinitionRequest request, Long actorId) {
        validateDefinition(request);
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (assignmentRepository.existsBySchedule_Id(scheduleId)) {
            throw new ScheduleConflictException(
                    "A schedule with assignment history cannot be edited. Create a new schedule instead."
            );
        }

        String name = request.name().trim();
        if (scheduleRepository.existsByNameIgnoreCaseAndIdNot(name, scheduleId)) {
            throw new ScheduleConflictException("A schedule with this name already exists.");
        }

        Map<String, Object> before = snapshot(schedule);
        applyDefinition(schedule, request, name);
        schedule.setUpdatedAtUtc(utcNow());
        Schedule saved = scheduleRepository.save(schedule);
        auditLogService.record(
                actorId,
                "SCHEDULE_UPDATED",
                "SCHEDULE",
                saved.getId().toString(),
                before,
                snapshot(saved)
        );
        return toResponse(saved);
    }

    @Transactional
    public ScheduleResponse setActive(Long scheduleId, boolean active, Long actorId) {        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (schedule.isActive() == active) {
            return toResponse(schedule);
        }

        boolean wasActive = schedule.isActive();
        schedule.setActive(active);
        schedule.setUpdatedAtUtc(utcNow());
        Schedule saved = scheduleRepository.save(schedule);
        auditLogService.record(
                actorId,
                active ? "SCHEDULE_ACTIVATED" : "SCHEDULE_DEACTIVATED",
                "SCHEDULE",
                saved.getId().toString(),
                Map.of("active", wasActive),
                Map.of("active", active)
        );
        return toResponse(saved);
    }

    /**
     * Refuses 409 while any active assignment exists. A schedule with no assignment
     * history at all is physically deleted (including schedule_working_day rows) in
     * one transaction; a schedule with any assignment history is soft-deleted so past
     * attendance keeps resolving its original shift.
     */
    @Transactional
    public void delete(Long scheduleId, Long actorId) {
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        java.time.LocalDate today = java.time.LocalDate.ofInstant(
                clock.instant(), java.time.ZoneId.of(companyTimeZone));
        long activeAssignments = assignmentRepository.countActiveAssignments(scheduleId, today);
        if (activeAssignments > 0) {
            throw new ScheduleConflictException(
                    "This schedule has " + activeAssignments
                            + " active assignment(s). End them before deleting it.");
        }
        if (!schedule.isActive()) {
            return;
        }
        Map<String, Object> before = snapshot(schedule);
        if (assignmentRepository.existsBySchedule_Id(scheduleId)) {
            schedule.setActive(false);
            schedule.setUpdatedAtUtc(utcNow());
            Schedule saved = scheduleRepository.save(schedule);
            auditLogService.record(
                    actorId,
                    "SCHEDULE_DELETED",
                    "SCHEDULE",
                    saved.getId().toString(),
                    before,
                    Map.of("active", false, "deleteType", "SOFT")
            );
        } else {
            // Hibernate removes the @ElementCollection rows (schedule_working_day)
            // before deleting the schedule row, in this same transaction.
            schedule.getWorkingDays().clear();
            scheduleRepository.delete(schedule);
            auditLogService.record(
                    actorId,
                    "SCHEDULE_DELETED",
                    "SCHEDULE",
                    scheduleId.toString(),
                    before,
                    Map.of("deleteType", "PHYSICAL")
            );
        }
    }

    @Transactional
    public ScheduleAssignmentResponse assign(
            Long scheduleId,
            Long employeeId,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            Long actorId
    ) {
        validateEffectiveDates(effectiveFrom, effectiveTo);
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
            if (!employee.isActive()) {
                throw new ScheduleConflictException("An inactive employee cannot receive a schedule assignment.");
            }
        Schedule schedule = scheduleRepository.findByIdForUpdate(scheduleId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
            if (!schedule.isActive()) {
                throw new ScheduleConflictException("An inactive schedule cannot be assigned.");
            }

        if (!assignmentRepository.findOverlappingAssignments(
                employeeId,
                effectiveFrom,
                effectiveTo,
                null
        ).isEmpty()) {
            throw new ScheduleConflictException("The employee already has a schedule during these dates.");
        }

        ScheduleAssignment assignment = new ScheduleAssignment();
        assignment.setSchedule(schedule);
        assignment.setEmployee(employee);
        assignment.setCreatedBy(employeeAccountRepository.getReferenceById(actorId));
        assignment.setEffectiveFrom(effectiveFrom);
        assignment.setEffectiveTo(effectiveTo);
        assignment.setCreatedAtUtc(utcNow());
        ScheduleAssignment saved = assignmentRepository.save(assignment);
        auditLogService.record(
                actorId,
                "SCHEDULE_ASSIGNED",
                "SCHEDULE_ASSIGNMENT",
                saved.getId().toString(),
                null,
                assignmentSnapshot(saved)
        );
        return toAssignmentResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ScheduleAssignmentResponse> listAssignments(Long scheduleId) {
        if (!scheduleRepository.existsById(scheduleId)) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        return assignmentRepository.findBySchedule_IdOrderByEffectiveFromDescIdDesc(scheduleId)
                .stream()
                .map(this::toAssignmentResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<ScheduleResponse> resolveForEmployeeWorkday(Long employeeId, LocalDate workday) {
        return assignmentRepository.findEffectiveAssignment(employeeId, workday)
                .map(assignment -> toResponse(assignment.getSchedule()));
    }

    @Transactional
    public ScheduleAssignmentResponse closeAssignment(Long assignmentId, LocalDate effectiveTo, Long actorId) {
        ScheduleAssignment current = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new ScheduleAssignmentNotFoundException(assignmentId));
        Long employeeId = current.getEmployee().getId();
        employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        ScheduleAssignment assignment = assignmentRepository.findByIdForUpdate(assignmentId)
                .orElseThrow(() -> new ScheduleAssignmentNotFoundException(assignmentId));
        validateEffectiveDates(assignment.getEffectiveFrom(), effectiveTo);

        if (assignment.getEffectiveTo() != null) {
            if (assignment.getEffectiveTo().equals(effectiveTo)) {
                return toAssignmentResponse(assignment);
            }
            throw new ScheduleConflictException("A closed schedule assignment cannot be changed.");
        }
        LocalDate today = companyToday();
        if (effectiveTo.isBefore(today)) {
            throw new ScheduleConflictException("A schedule assignment cannot be closed before today.");
        }
        if (!assignmentRepository.findOverlappingAssignments(
                employeeId,
                assignment.getEffectiveFrom(),
                effectiveTo,
                assignmentId
        ).isEmpty()) {
            throw new ScheduleConflictException("The schedule assignment end date overlaps another assignment.");
        }

        Map<String, Object> before = assignmentSnapshot(assignment);
        assignment.setEffectiveTo(effectiveTo);
        ScheduleAssignment saved = assignmentRepository.save(assignment);
        auditLogService.record(
                actorId,
                "SCHEDULE_ASSIGNMENT_CLOSED",
                "SCHEDULE_ASSIGNMENT",
                saved.getId().toString(),
                before,
                assignmentSnapshot(saved)
        );
        return toAssignmentResponse(saved);
    }

    private void validateDefinition(ScheduleDefinitionRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ScheduleValidationException("Schedule name is required.");
        }
        if (request.scheduleType() == null) {
            throw new ScheduleValidationException("Schedule type is required.");
        }
        if (request.workingDays() == null || request.workingDays().isEmpty()
                || request.workingDays().stream().anyMatch(day -> day == null || day < 1 || day > 7)) {
            throw new ScheduleValidationException("Choose at least one valid ISO weekday (Monday=1 to Sunday=7).");
        }
        if (request.gracePeriodMinutes() != null && request.gracePeriodMinutes() < 0) {
            throw new ScheduleValidationException("Grace period cannot be negative.");
        }

        boolean hasAllowedStart = request.allowedStartTime() != null;
        boolean hasAllowedEnd = request.allowedEndTime() != null;
        if (hasAllowedStart != hasAllowedEnd
                || (hasAllowedStart && !request.allowedEndTime().isAfter(request.allowedStartTime()))) {
            throw new ScheduleValidationException("Allowed start and end times must form a valid time window.");
        }

        if (request.scheduleType() == ScheduleType.FIXED) {
            if (request.fixedStartTime() == null || request.fixedEndTime() == null
                    || !request.fixedEndTime().isAfter(request.fixedStartTime())) {
                throw new ScheduleValidationException(
                        "A fixed schedule requires start and end times."
                );
            }
        } else if (request.fixedStartTime() != null || request.fixedEndTime() != null
                || request.requiredMinutes() == null || request.requiredMinutes() <= 0) {
            throw new ScheduleValidationException(
                    "A flexible schedule requires positive required minutes and cannot set fixed times."
            );
        }
    }

    private void validateEffectiveDates(LocalDate effectiveFrom, LocalDate effectiveTo) {
        if (effectiveFrom == null || (effectiveTo != null && effectiveTo.isBefore(effectiveFrom))) {
            throw new ScheduleValidationException("Schedule assignment dates are invalid.");
        }
    }

    private void applyDefinition(Schedule schedule, ScheduleDefinitionRequest request, String name) {
        schedule.setName(name);
        schedule.setScheduleType(request.scheduleType());
        schedule.setFixedStartTime(request.fixedStartTime());
        schedule.setFixedEndTime(request.fixedEndTime());
        schedule.setRequiredMinutes(request.requiredMinutes());
        schedule.setAllowedStartTime(request.allowedStartTime());
        schedule.setAllowedEndTime(request.allowedEndTime());
        schedule.setGracePeriodMinutes(request.gracePeriodMinutes());
        schedule.setBreakAllowanceMinutes(request.breakAllowanceMinutes());
        if (request.scheduleType() == ScheduleType.FIXED && request.gracePeriodMinutes() == null) {
            log.warn(
                    "Schedule '{}' has no grace period configured. Lateness uses 0 minutes until an admin sets one.",
                    name
            );
        }
        schedule.setWorkingDays(request.workingDays());
    }

    private ScheduleResponse toResponse(Schedule schedule) {
        return new ScheduleResponse(
                schedule.getId(),
                schedule.getName(),
                schedule.getScheduleType(),
                schedule.getFixedStartTime(),
                schedule.getFixedEndTime(),
                schedule.getRequiredMinutes(),
                schedule.getAllowedStartTime(),
                schedule.getAllowedEndTime(),
                schedule.getGracePeriodMinutes(),
                schedule.getBreakAllowanceMinutes(),
                new ArrayList<>(new TreeSet<>(schedule.getWorkingDays())),
                schedule.isActive(),
                schedule.getCreatedAtUtc(),
                schedule.getUpdatedAtUtc()
        );
    }

    private ScheduleAssignmentResponse toAssignmentResponse(ScheduleAssignment assignment) {
        EmployeeAccount employee = assignment.getEmployee();
        return new ScheduleAssignmentResponse(
                assignment.getId(),
                assignment.getSchedule().getId(),
                assignment.getSchedule().getName(),
                employee.getId(),
                employee.getEmployeeCode(),
                employee.getFirstName() + " " + employee.getLastName(),
                assignment.getEffectiveFrom(),
                assignment.getEffectiveTo()
        );
    }

    private Map<String, Object> snapshot(Schedule schedule) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("name", schedule.getName());
        values.put("scheduleType", schedule.getScheduleType().name());
        values.put("fixedStartTime", schedule.getFixedStartTime());
        values.put("fixedEndTime", schedule.getFixedEndTime());
        values.put("requiredMinutes", schedule.getRequiredMinutes());
        values.put("allowedStartTime", schedule.getAllowedStartTime());
        values.put("allowedEndTime", schedule.getAllowedEndTime());
        values.put("gracePeriodMinutes", schedule.getGracePeriodMinutes());
        values.put("workingDays", new TreeSet<>(schedule.getWorkingDays()));
        values.put("active", schedule.isActive());
        return values;
    }

    private Map<String, Object> assignmentSnapshot(ScheduleAssignment assignment) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("scheduleId", assignment.getSchedule().getId());
        values.put("employeeId", assignment.getEmployee().getId());
        values.put("effectiveFrom", assignment.getEffectiveFrom());
        values.put("effectiveTo", assignment.getEffectiveTo());
        return values;
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private LocalDate companyToday() {
        if (companyTimeZone == null || companyTimeZone.isBlank()) {
            throw new ScheduleConfigurationException(
                    "Schedule assignments cannot be closed until the company timezone is configured."
            );
        }
        try {
            return LocalDate.now(clock.withZone(ZoneId.of(companyTimeZone)));
        } catch (DateTimeException exception) {
            throw new ScheduleConfigurationException("The configured company timezone is invalid.", exception);
        }
    }
}
