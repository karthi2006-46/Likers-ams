package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceCalculationService;
import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.attendance.AttendanceDayType;
import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceMetrics;
import com.likers.ams.attendance.AttendanceResponse;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.attendance.AttendanceState;
import com.likers.ams.attendance.AttendanceTone;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.task.TaskAssignment;
import com.likers.ams.task.TaskAssignmentRepository;
import com.likers.ams.task.TaskAssignmentStatus;
import com.likers.ams.task.TaskExtensionRequest;
import com.likers.ams.task.TaskExtensionRequestRepository;
import com.likers.ams.task.TaskExtensionStatus;
import com.likers.ams.task.TaskTimerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AttendanceReportService {
    /** Documented maximums so a report can never exhaust memory. */
    public static final int MAX_REPORT_DAYS = 92;
    public static final int MAX_REPORT_EMPLOYEES = 200;

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final AttendanceManagementService attendanceManagementService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceCalculationService calculationService;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final TaskExtensionRequestRepository taskExtensionRequestRepository;
    private final TaskTimerService taskTimerService;
    private final Clock clock;
    private final String companyTimeZone;

    public AttendanceReportService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            AttendanceManagementService attendanceManagementService,
            AttendanceCalendarService calendarService,
            AttendanceCalculationService calculationService,
            EmployeeAccountRepository employeeAccountRepository,
            TaskAssignmentRepository taskAssignmentRepository,
            TaskExtensionRequestRepository taskExtensionRequestRepository,
            TaskTimerService taskTimerService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.attendanceManagementService = attendanceManagementService;
        this.calendarService = calendarService;
        this.calculationService = calculationService;
        this.employeeAccountRepository = employeeAccountRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.taskExtensionRequestRepository = taskExtensionRequestRepository;
        this.taskTimerService = taskTimerService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Transactional(readOnly = true)
    public AttendanceReportResponse attendanceReport(
            AttendanceReportPeriod period,
            LocalDate anchorDate,
            Long employeeId
    ) {
        LocalDate from = startDate(period, anchorDate);
        LocalDate to = endDate(period, from);
        List<AttendanceSession> sessions = employeeId == null
                ? attendanceSessionRepository.findByWorkdayBetweenOrderByWorkdayDesc(from, to)
                : attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                        employeeId, from, to
                );
        List<AttendanceResponse> responses = attendanceManagementService.attendanceResponses(sessions);
        Map<Long, SummaryAccumulator> summaries = new LinkedHashMap<>();
        long totalWorkedSeconds = 0;
        long totalBreakSeconds = 0;
        long completedSessions = 0;

        for (int index = 0; index < sessions.size(); index++) {
            AttendanceSession session = sessions.get(index);
            AttendanceResponse response = responses.get(index);
            EmployeeAccount employee = session.getEmployee();
            SummaryAccumulator summary = summaries.computeIfAbsent(
                    employee.getId(),
                    ignored -> new SummaryAccumulator(
                            employee.getId(),
                            employee.getEmployeeCode(),
                            employee.getFirstName() + " " + employee.getLastName()
                    )
            );
            summary.sessionCount++;
            summary.workedSeconds += response.workedSeconds();
            summary.breakSeconds += response.breakSeconds();
            totalWorkedSeconds += response.workedSeconds();
            totalBreakSeconds += response.breakSeconds();
            if (response.state() == AttendanceState.COMPLETED) {
                summary.completedSessionCount++;
                completedSessions++;
            }
        }

        List<EmployeeAttendanceSummary> employees = new ArrayList<>(summaries.size());
        summaries.values().forEach(summary -> employees.add(summary.toResponse()));
        return new AttendanceReportResponse(
                period,
                from,
                to,
                LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC),
                sessions.size(),
                completedSessions,
                totalWorkedSeconds,
                totalBreakSeconds,
                List.copyOf(employees)
        );
    }

    /** Payroll attendance report: every number comes from the shared calculation service. */
    @Transactional(readOnly = true)
    public PayrollReport payrollReport(PayrollReportRequest request, String generatedBy) {
        LocalDate from = request.resolvedFrom();
        LocalDate to = request.resolvedTo();
        validateRange(from, to);
        List<EmployeeAccount> employees = resolveEmployees(request.employeeIds());
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        List<PayrollReport.Row> rows = new ArrayList<>();
        List<PayrollReport.EmployeeTotals> totals = new ArrayList<>();
        Map<Long, TotalsAccumulator> accumulators = new LinkedHashMap<>();

        for (EmployeeAccount employee : employees) {
            TotalsAccumulator totalsAccumulator = new TotalsAccumulator(employee);
            accumulators.put(employee.getId(), totalsAccumulator);
            for (LocalDate date = from; !date.isAfter(to) && !date.isAfter(today); date = date.plusDays(1)) {
                List<AttendanceSession> sessions =
                        attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                                employee.getId(), date);
                List<AttendanceBreak> breaks = sessions.isEmpty()
                        ? List.of()
                        : attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(
                                sessions.stream().map(AttendanceSession::getId).toList());
                var schedule = calendarService.scheduleFor(employee.getId(), date);
                AttendanceDayType dayType = calendarService.dayType(employee.getId(), date, schedule);
                AttendanceMetrics metrics = calculationService.calculate(
                        schedule, dayType, sessions, breaks, zone, clock.instant());
                PayrollDayStatus status = dayStatus(sessions, dayType, date, today);
                LocalDateTime signIn = sessions.stream()
                        .map(AttendanceSession::getClockInAtUtc)
                        .min(LocalDateTime::compareTo)
                        .orElse(null);
                LocalDateTime signOut = sessions.stream()
                        .map(AttendanceSession::getClockOutAtUtc)
                        .filter(java.util.Objects::nonNull)
                        .max(LocalDateTime::compareTo)
                        .orElse(null);

                rows.add(new PayrollReport.Row(
                        employee.getId(),
                        employee.getEmployeeCode(),
                        employee.getFirstName() + " " + employee.getLastName(),
                        date,
                        status,
                        signIn,
                        signOut,
                        metrics.lateMinutes() * 60,
                        metrics.loginSeconds(),
                        metrics.netWorkSeconds(),
                        metrics.breakSeconds(),
                        metrics.overtimeSeconds(),
                        metrics.shortfallSeconds(),
                        metrics.netWorkTone(),
                        metrics.breakTone(),
                        flags(metrics)
                ));
                totalsAccumulator.add(status, metrics);
            }
            totals.add(totalsAccumulator.toResponse());
        }

        return new PayrollReport(
                from,
                to,
                nowUtc,
                companyTimeZone,
                generatedBy,
                List.copyOf(rows),
                List.copyOf(totals)
        );
    }

    /** Performance report metrics (Policy 6.2). No composite score. */
    @Transactional(readOnly = true)
    public PerformanceReport performanceReport(Long employeeId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        EmployeeAccount employee = employeeAccountRepository.findById(employeeId)
                .filter(account -> account.getRole() == EmployeeRole.EMPLOYEE)
                .orElseThrow(() -> new com.likers.ams.employee.EmployeeNotFoundException(employeeId));
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);

        int presentDays = 0;
        int absentDays = 0;
        int leaveDays = 0;
        int lateDays = 0;
        long netWork = 0;
        long shift = 0;
        long breakTime = 0;
        long overtime = 0;
        long shortfall = 0;
        int daysOverBreakLimit = 0;
        int daysWithSessions = 0;

        for (LocalDate date = from; !date.isAfter(to) && !date.isAfter(today); date = date.plusDays(1)) {
            List<AttendanceSession> sessions =
                    attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(employeeId, date);
            List<AttendanceBreak> breaks = sessions.isEmpty()
                    ? List.of()
                    : attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(
                            sessions.stream().map(AttendanceSession::getId).toList());
            var schedule = calendarService.scheduleFor(employeeId, date);
            AttendanceDayType dayType = calendarService.dayType(employeeId, date, schedule);
            AttendanceMetrics metrics = calculationService.calculate(
                    schedule, dayType, sessions, breaks, zone, clock.instant());
            PayrollDayStatus status = dayStatus(sessions, dayType, date, today);
            if (status == PayrollDayStatus.PRESENT || status == PayrollDayStatus.INCOMPLETE) {
                presentDays++;
                daysWithSessions++;
                netWork += metrics.netWorkSeconds();
                breakTime += metrics.breakSeconds();
                overtime += metrics.overtimeSeconds();
                shortfall += metrics.shortfallSeconds();
                if (metrics.late()) {
                    lateDays++;
                }
                if (metrics.breakTone() == AttendanceTone.RED) {
                    daysOverBreakLimit++;
                }
                shift += scheduledSeconds(schedule);
            } else if (status == PayrollDayStatus.ABSENT) {
                absentDays++;
                shortfall += metrics.requiredNetSeconds();
            } else if (status == PayrollDayStatus.LEAVE) {
                leaveDays++;
            }
        }

        double punctuality = daysWithSessions == 0
                ? 0.0
                : Math.round((daysWithSessions - lateDays) * 1000.0 / daysWithSessions) / 10.0;

        List<TaskAssignment> assignments = taskAssignmentRepository
                .findByEmployee_Id(employeeId, PageRequest.of(0, 1000))
                .getContent();
        List<TaskExtensionRequest> extensions = taskExtensionRequestRepository
                .findByEmployee_IdOrderByRequestedAtUtcDesc(employeeId, PageRequest.of(0, 1000))
                .getContent();
        int tasksAssigned = 0;
        int tasksCompleted = 0;
        int tasksCompletedOnTime = 0;
        long taskTime = 0;
        for (TaskAssignment assignment : assignments) {
            LocalDate planned = assignment.getScheduledFor();
            if (planned == null || planned.isBefore(from) || planned.isAfter(to)) {
                continue;
            }
            tasksAssigned++;
            taskTime += taskTimerService.totalWorkedSeconds(assignment.getId());
            if (assignment.getStatus() == TaskAssignmentStatus.DONE) {
                tasksCompleted++;
                LocalDate due = assignment.getEffectiveDueOn() != null
                        ? assignment.getEffectiveDueOn()
                        : assignment.getTask().getDueOn();
                if (due == null || !assignment.getUpdatedAtUtc().toLocalDate().isAfter(due)) {
                    tasksCompletedOnTime++;
                }
            }
        }
        int extensionsRequested = 0;
        int extensionsApproved = 0;
        int extensionsRejected = 0;
        for (TaskExtensionRequest extension : extensions) {
            LocalDate requested = extension.getRequestedAtUtc().toLocalDate();
            if (requested.isBefore(from) || requested.isAfter(to)) {
                continue;
            }
            extensionsRequested++;
            if (extension.getStatus() == TaskExtensionStatus.APPROVED) {
                extensionsApproved++;
            } else if (extension.getStatus() == TaskExtensionStatus.REJECTED) {
                extensionsRejected++;
            }
        }

        List<String> notes = List.of(
                "Punctuality % = (days with a session and no late sign-in / days with a session) x 100.",
                "Task time counts assignments scheduled in the period (sum of timer segments).",
                "No composite score is calculated."
        );
        return new PerformanceReport(
                employee.getId(),
                employee.getFirstName() + " " + employee.getLastName(),
                from,
                to,
                LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC),
                companyTimeZone,
                presentDays,
                absentDays,
                leaveDays,
                lateDays,
                punctuality,
                netWork,
                shift,
                breakTime,
                overtime,
                shortfall,
                tasksAssigned,
                tasksCompleted,
                tasksCompletedOnTime,
                extensionsRequested,
                extensionsApproved,
                extensionsRejected,
                taskTime,
                daysOverBreakLimit,
                daysWithSessions == 0 ? 0 : breakTime / daysWithSessions,
                notes
        );
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new ReportRangeException("The report date range is invalid.");
        }
        if (Duration.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()).toDays() > MAX_REPORT_DAYS) {
            throw new ReportRangeException(
                    "The report range is limited to " + MAX_REPORT_DAYS + " days.");
        }
    }

    private List<EmployeeAccount> resolveEmployees(List<Long> employeeIds) {
        List<EmployeeAccount> employees;
        if (employeeIds == null || employeeIds.isEmpty()) {
            employees = employeeAccountRepository.findByRoleAndActiveTrue(
                    EmployeeRole.EMPLOYEE, PageRequest.of(0, MAX_REPORT_EMPLOYEES)).getContent();
        } else {
            if (employeeIds.size() > MAX_REPORT_EMPLOYEES) {
                throw new ReportRangeException(
                        "The report is limited to " + MAX_REPORT_EMPLOYEES + " employees.");
            }
            employees = employeeIds.stream()
                    .distinct()
                    .map(id -> employeeAccountRepository.findById(id)
                            .filter(account -> account.getRole() == EmployeeRole.EMPLOYEE)
                            .orElseThrow(() -> new com.likers.ams.employee.EmployeeNotFoundException(id)))
                    .toList();
        }
        if (employees.size() > MAX_REPORT_EMPLOYEES) {
            throw new ReportRangeException(
                    "The report is limited to " + MAX_REPORT_EMPLOYEES + " employees.");
        }
        return employees;
    }

    private PayrollDayStatus dayStatus(
            List<AttendanceSession> sessions,
            AttendanceDayType dayType,
            LocalDate date,
            LocalDate today
    ) {
        if (!sessions.isEmpty()) {
            boolean incomplete = sessions.stream().anyMatch(session ->
                    "INCOMPLETE".equals(session.getAttendanceDayStatus())
                            || (session.getClockOutAtUtc() == null && date.isBefore(today)));
            return incomplete ? PayrollDayStatus.INCOMPLETE : PayrollDayStatus.PRESENT;
        }
        return switch (dayType) {
            case LEAVE -> PayrollDayStatus.LEAVE;
            case HOLIDAY -> PayrollDayStatus.HOLIDAY;
            case WEEKLY_OFF -> PayrollDayStatus.WEEKLY_OFF;
            case WORKING_DAY -> PayrollDayStatus.ABSENT;
        };
    }

    private String flags(AttendanceMetrics metrics) {
        List<String> flags = new ArrayList<>();
        if (metrics.lateMinutes() > 0) {
            flags.add("Late");
        }
        if (metrics.breakTone() == AttendanceTone.RED) {
            flags.add("OVER BREAK");
        }
        if (metrics.shortfallSeconds() > 0) {
            flags.add("SHORTFALL");
        }
        if (metrics.overtimeSeconds() > 0) {
            flags.add("OVERTIME");
        }
        return String.join(", ", flags);
    }

    private long scheduledSeconds(com.likers.ams.schedule.api.ScheduleResponse schedule) {
        if (schedule == null) {
            return 0;
        }
        if (schedule.fixedStartTime() != null && schedule.fixedEndTime() != null) {
            return Math.max(0, Duration.between(
                    schedule.fixedStartTime(), schedule.fixedEndTime()).toSeconds());
        }
        return schedule.requiredMinutes() == null ? 0 : schedule.requiredMinutes() * 60L;
    }

    private LocalDate startDate(AttendanceReportPeriod period, LocalDate anchorDate) {
        return switch (period) {
            case DAILY -> anchorDate;
            case WEEKLY -> anchorDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
            case MONTHLY -> anchorDate.withDayOfMonth(1);
            case YEARLY -> anchorDate.withDayOfYear(1);
        };
    }

    private LocalDate endDate(AttendanceReportPeriod period, LocalDate from) {
        return switch (period) {
            case DAILY -> from;
            case WEEKLY -> from.plusDays(6);
            case MONTHLY -> from.withDayOfMonth(from.lengthOfMonth());
            case YEARLY -> from.withDayOfYear(from.lengthOfYear());
        };
    }

    private static final class SummaryAccumulator {
        private final Long employeeId;
        private final String employeeCode;
        private final String employeeName;
        private long sessionCount;
        private long completedSessionCount;
        private long workedSeconds;
        private long breakSeconds;

        private SummaryAccumulator(Long employeeId, String employeeCode, String employeeName) {
            this.employeeId = employeeId;
            this.employeeCode = employeeCode;
            this.employeeName = employeeName;
        }

        private EmployeeAttendanceSummary toResponse() {
            return new EmployeeAttendanceSummary(
                    employeeId,
                    employeeCode,
                    employeeName,
                    sessionCount,
                    completedSessionCount,
                    workedSeconds,
                    breakSeconds
            );
        }
    }

    private static final class TotalsAccumulator {
        private final EmployeeAccount employee;
        private int presentDays;
        private int absentDays;
        private int leaveDays;
        private int lateDays;
        private long netWork;
        private long breakTime;
        private long overtime;
        private long shortfall;

        private TotalsAccumulator(EmployeeAccount employee) {
            this.employee = employee;
        }

        private void add(PayrollDayStatus status, AttendanceMetrics metrics) {
            if (status == PayrollDayStatus.PRESENT || status == PayrollDayStatus.INCOMPLETE) {
                presentDays++;
                netWork += metrics.netWorkSeconds();
                breakTime += metrics.breakSeconds();
                overtime += metrics.overtimeSeconds();
                shortfall += metrics.shortfallSeconds();
                if (metrics.late()) {
                    lateDays++;
                }
            } else if (status == PayrollDayStatus.ABSENT) {
                absentDays++;
            } else if (status == PayrollDayStatus.LEAVE) {
                leaveDays++;
            }
        }

        private PayrollReport.EmployeeTotals toResponse() {
            return new PayrollReport.EmployeeTotals(
                    employee.getId(),
                    employee.getEmployeeCode(),
                    employee.getFirstName() + " " + employee.getLastName(),
                    presentDays,
                    absentDays,
                    leaveDays,
                    lateDays,
                    netWork,
                    breakTime,
                    overtime,
                    shortfall
            );
        }
    }
}
