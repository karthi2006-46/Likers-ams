package com.likers.ams.workreport;

import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.workreport.api.AdminWorkReportHistoryDetailResponse;
import com.likers.ams.workreport.api.AdminWorkReportHistoryListResponse;
import com.likers.ams.workreport.api.AdminWorkReportHistoryMissingResponse;
import com.likers.ams.workreport.api.WorkReportHistoryDetailResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.likers.ams.report.AttendanceReportPeriod.DAILY;

/** Read-only admin view of stored work report copies (E3). Never sends email or modifies history. */
@Service
public class AdminWorkReportHistoryService {
    public static final int MAX_PAGE_SIZE = 100;
    public static final String AUDIT_ACTION = "ADMIN_WORK_REPORT_HISTORY_VIEWED";
    public static final String AUDIT_ENTITY_TYPE = "WORK_REPORT_HISTORY";

    private static final DateTimeFormatter SENT_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.ENGLISH);

    private final WorkReportHistoryRepository repository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AttendanceCalendarService attendanceCalendarService;
    private final AuditLogService auditLogService;
    private final CompanyPeriodResolver periodResolver;
    private final boolean auditAdminViews;

    public AdminWorkReportHistoryService(
            WorkReportHistoryRepository repository,
            EmployeeAccountRepository employeeAccountRepository,
            AttendanceCalendarService attendanceCalendarService,
            AuditLogService auditLogService,
            CompanyPeriodResolver periodResolver,
            @Value("${ams.work-report-history.audit-admin-views:false}") boolean auditAdminViews
    ) {
        this.repository = repository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.attendanceCalendarService = attendanceCalendarService;
        this.auditLogService = auditLogService;
        this.periodResolver = periodResolver;
        this.auditAdminViews = auditAdminViews;
    }

    public AdminWorkReportHistoryListResponse list(
            AttendanceReportPeriod period, LocalDate date, Long employeeId, int page, int size
    ) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new WorkReportValidationException(
                    "page must be 0 or greater and size must be between 1 and " + MAX_PAGE_SIZE + ".");
        }
        if (employeeId != null && employeeId <= 0) {
            throw new WorkReportValidationException("employeeId must be a positive number.");
        }
        CompanyPeriodResolver.ReportPeriodRange range = periodResolver.resolve(period, date);
        range.validate();

        Pageable pageable = PageRequest.of(page, size);
        Page<WorkReportHistory> stored = employeeId == null
                ? repository.findByReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                        range.from(), range.to(), pageable)
                : repository.findByEmployeeIdAndReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                        employeeId, range.from(), range.to(), pageable);

        Map<Long, EmployeeAccount> employees = employeeDirectory(stored.getContent());
        List<AdminWorkReportHistoryListResponse.Entry> rows = stored.getContent().stream()
                .map(report -> toEntry(report, employees.get(report.getEmployeeId()), range.zone()))
                .toList();

        // One query for the whole selected period; aggregation happens on the server.
        List<WorkReportHistory> forSummary = repository.findForSummary(
                range.from(), range.to(), employeeId);
        AdminWorkReportHistoryListResponse.Summary summary = summarize(forSummary);

        return new AdminWorkReportHistoryListResponse(
                rows, summary, stored.getNumber(), stored.getSize(),
                stored.getTotalElements(), stored.getTotalPages());
    }

    public AdminWorkReportHistoryDetailResponse detail(Long actorId, Long reportId) {
        WorkReportHistory report = repository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Work report not found."));
        ZoneId zone = periodResolver.resolve(DAILY, report.getReportDate()).zone();
        StatusCounts counts = countStatuses(report.getItemsJson());
        AdminWorkReportHistoryDetailResponse.EmployeeBlock employee =
                employeeAccountRepository.findById(report.getEmployeeId())
                        .map(this::toEmployeeBlock)
                        .orElse(null);

        // Optional audit: actor, report id and time only, never report content.
        if (auditAdminViews) {
            auditLogService.record(actorId, AUDIT_ACTION, AUDIT_ENTITY_TYPE,
                    reportId.toString(), null, null);
        }

        return new AdminWorkReportHistoryDetailResponse(
                report.getId(),
                employee,
                report.getReportDate(),
                formatSentAt(report.getSentAtUtc(), zone),
                report.getSummary(),
                itemCount(report.getItemsJson()),
                counts.completed(),
                counts.inProgress(),
                counts.notStarted(),
                counts.blocked(),
                toItems(report.getItemsJson()),
                hasTomorrowPlan(report.getTomorrowPlan()),
                report.getTomorrowPlan(),
                toAttendance(report.getAttendanceJson())
        );
    }

    /**
     * Active EMPLOYEE accounts with no history row on the chosen day who are working
     * that day according to the shared AttendanceCalendarService (leave, holiday and
     * weekly off are excluded there, not duplicated here).
     */
    public AdminWorkReportHistoryMissingResponse missing(LocalDate date) {
        LocalDate chosenDate = date == null
                ? periodResolver.resolve(DAILY, null).from()
                : date;
        Set<Long> submitted = new HashSet<>(repository.findEmployeeIdsByReportDate(chosenDate));
        List<AdminWorkReportHistoryMissingResponse.Entry> missing = new ArrayList<>();
        for (EmployeeAccount employee : employeeAccountRepository
                .findByRoleAndActiveTrue(EmployeeRole.EMPLOYEE, Pageable.unpaged())
                .getContent()) {
            if (submitted.contains(employee.getId())) {
                continue;
            }
            if (!attendanceCalendarService.isWorkingDay(employee.getId(), chosenDate)) {
                continue;
            }
            String name = (employee.getFirstName() + " " + employee.getLastName()).trim();
            missing.add(new AdminWorkReportHistoryMissingResponse.Entry(
                    employee.getId(),
                    employee.getEmployeeCode(),
                    name,
                    employee.getDepartment()
            ));
        }
        missing.sort(Comparator.comparing(AdminWorkReportHistoryMissingResponse.Entry::employeeCode,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        return new AdminWorkReportHistoryMissingResponse(chosenDate, missing);
    }

    private Map<Long, EmployeeAccount> employeeDirectory(List<WorkReportHistory> reports) {
        Set<Long> ids = reports.stream()
                .map(WorkReportHistory::getEmployeeId)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return employeeAccountRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(EmployeeAccount::getId, Function.identity()));
    }

    private AdminWorkReportHistoryListResponse.Entry toEntry(
            WorkReportHistory report, EmployeeAccount employee, ZoneId zone
    ) {
        StatusCounts counts = countStatuses(report.getItemsJson());
        String name = employee == null ? null
                : (employee.getFirstName() + " " + employee.getLastName()).trim();
        return new AdminWorkReportHistoryListResponse.Entry(
                report.getId(),
                name,
                employee == null ? null : employee.getEmployeeCode(),
                employee == null ? null : employee.getDepartment(),
                report.getReportDate(),
                itemCount(report.getItemsJson()),
                counts.completed(),
                counts.inProgress(),
                counts.notStarted(),
                counts.blocked(),
                hasTomorrowPlan(report.getTomorrowPlan()),
                formatSentAt(report.getSentAtUtc(), zone)
        );
    }

    private AdminWorkReportHistoryDetailResponse.EmployeeBlock toEmployeeBlock(EmployeeAccount employee) {
        return new AdminWorkReportHistoryDetailResponse.EmployeeBlock(
                employee.getId(),
                employee.getEmployeeCode(),
                employee.getFirstName(),
                employee.getLastName(),
                employee.getDepartment(),
                employee.getDesignation()
        );
    }

    private AdminWorkReportHistoryListResponse.Summary summarize(List<WorkReportHistory> reports) {
        Set<Long> distinctEmployees = new HashSet<>();
        long completed = 0;
        long inProgress = 0;
        long notStarted = 0;
        long blocked = 0;
        for (WorkReportHistory report : reports) {
            distinctEmployees.add(report.getEmployeeId());
            StatusCounts counts = countStatuses(report.getItemsJson());
            completed += counts.completed();
            inProgress += counts.inProgress();
            notStarted += counts.notStarted();
            blocked += counts.blocked();
        }
        return new AdminWorkReportHistoryListResponse.Summary(
                reports.size(), distinctEmployees.size(), completed, inProgress, notStarted, blocked);
    }

    private StatusCounts countStatuses(List<Map<String, Object>> items) {
        int completed = 0;
        int inProgress = 0;
        int notStarted = 0;
        int blocked = 0;
        if (items != null) {
            for (Map<String, Object> row : items) {
                String status = text(row.get("status"));
                if ("COMPLETED".equals(status)) {
                    completed++;
                } else if ("IN_PROGRESS".equals(status)) {
                    inProgress++;
                } else if ("NOT_STARTED".equals(status)) {
                    notStarted++;
                } else if ("BLOCKED".equals(status)) {
                    blocked++;
                }
            }
        }
        return new StatusCounts(completed, inProgress, notStarted, blocked);
    }

    private int itemCount(List<Map<String, Object>> items) {
        return items == null ? 0 : items.size();
    }

    private boolean hasTomorrowPlan(String plan) {
        return plan != null && !plan.isBlank();
    }

    private String formatSentAt(LocalDateTime sentAtUtc, ZoneId zone) {
        if (sentAtUtc == null) {
            return null;
        }
        LocalDateTime companyTime = LocalDateTime.ofInstant(
                sentAtUtc.toInstant(ZoneOffset.UTC), zone);
        return SENT_TIME_FORMAT.format(companyTime) + " " + zone.getId();
    }

    private List<WorkReportHistoryDetailResponse.Item> toItems(List<Map<String, Object>> items) {
        List<WorkReportHistoryDetailResponse.Item> result = new ArrayList<>();
        if (items != null) {
            for (Map<String, Object> row : items) {
                result.add(new WorkReportHistoryDetailResponse.Item(
                        text(row.get("title")),
                        text(row.get("project")),
                        text(row.get("priority")),
                        intValue(row.get("minutes")),
                        text(row.get("note")),
                        text(row.get("status")),
                        text(row.get("systemStatus"))
                ));
            }
        }
        return result;
    }

    private WorkReportHistoryDetailResponse.Attendance toAttendance(Map<String, Object> att) {
        return new WorkReportHistoryDetailResponse.Attendance(
                att != null && Boolean.TRUE.equals(att.get("recorded")),
                att == null ? null : text(att.get("scheduleLabel")),
                att == null ? null : text(att.get("firstSignIn")),
                att == null ? null : text(att.get("lastSignOut")),
                att == null || att.get("sessions") == null
                        ? List.of() : stringList(att.get("sessions")),
                att == null ? null : text(att.get("loginTime")),
                att == null ? null : text(att.get("breakTime")),
                att == null ? null : text(att.get("netWorkTime")),
                att == null ? null : text(att.get("lateBy")),
                att == null ? null : text(att.get("overtime"))
        );
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private int intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(this::text).toList();
        }
        return List.of();
    }

    private record StatusCounts(int completed, int inProgress, int notStarted, int blocked) {
    }
}
