package com.likers.ams.workreport;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.notification.EmailMessage;
import com.likers.ams.notification.EmailSender;
import com.likers.ams.notification.EmailTemplates;
import com.likers.ams.notification.NotificationChannel;
import com.likers.ams.notification.NotificationDeliveryRepository;
import com.likers.ams.notification.NotificationDeliveryStatus;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.report.ReportTextSanitizer;
import com.likers.ams.task.TaskTimerRepository;
import com.likers.ams.workreport.api.EmployeeWorkReportSendRequest;
import com.likers.ams.workreport.api.TrackedTasksResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static com.likers.ams.report.AttendanceReportPeriod.DAILY;

/**
 * Email-only employee daily work report. Deliberately NOT transactional and NOT
 * backed by NotificationService, notification or notification_delivery writes:
 * report content is never persisted or logged. Sends synchronously through the
 * existing EmailSender, respecting the daily quota with an in-memory counter
 * for direct sends added to the dispatcher's SENT count.
 */
@Service
public class EmployeeWorkReportEmailService {
    public static final String REPORT_HEADER = "X-AMS-Report";
    private static final Logger log = LoggerFactory.getLogger(EmployeeWorkReportEmailService.class);
    private static final int MAX_LOG_FRAMES = 5;
    private static final int MAX_SUMMARY_LENGTH = 2000;
    private static final int MAX_TOMORROW_PLAN_LENGTH = 2000;
    private static final int MAX_ITEMS = 50;
    private static final int MAX_MINUTES = 1440;

    private final EmailSender emailSender;
    private final EmailTemplates emailTemplates;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final TaskTimerRepository taskTimerRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final WorkReportAttendanceReader attendanceReader;
    private final CompanyPeriodResolver companyPeriodResolver;
    private final Clock clock;
    private final boolean emailEnabled;
    private final String recipient;
    private final String companyName;
    private final int dailyLimit;
    private final int maxAgeDays;
    private final long doubleSendGuardSeconds;

    private final Map<LocalDate, AtomicInteger> sentReportsByDay = new ConcurrentHashMap<>();
    private final Map<String, Instant> inFlight = new ConcurrentHashMap<>();

    public EmployeeWorkReportEmailService(
            EmailSender emailSender,
            EmailTemplates emailTemplates,
            EmployeeAccountRepository employeeAccountRepository,
            TaskTimerRepository taskTimerRepository,
            NotificationDeliveryRepository deliveryRepository,
            WorkReportAttendanceReader attendanceReader,
            CompanyPeriodResolver companyPeriodResolver,
            Clock clock,
            @Value("${ams.notifications.email.enabled:false}") boolean emailEnabled,
            @Value("${ams.work-report.recipient:}") String recipient,
            @Value("${ams.company.name:}") String companyName,
            @Value("${ams.notifications.email.daily-limit:90}") int dailyLimit,
            @Value("${ams.work-report.max-age-days:7}") int maxAgeDays,
            @Value("${ams.work-report.double-send-guard-seconds:5}") long doubleSendGuardSeconds
    ) {
        this.emailSender = emailSender;
        this.emailTemplates = emailTemplates;
        this.employeeAccountRepository = employeeAccountRepository;
        this.taskTimerRepository = taskTimerRepository;
        this.deliveryRepository = deliveryRepository;
        this.attendanceReader = attendanceReader;
        this.companyPeriodResolver = companyPeriodResolver;
        this.clock = clock;
        this.emailEnabled = emailEnabled;
        this.recipient = recipient;
        this.companyName = companyName;
        this.dailyLimit = dailyLimit;
        this.maxAgeDays = maxAgeDays;
        this.doubleSendGuardSeconds = Math.max(1, doubleSendGuardSeconds);
    }

    /** Returns the company-local today plus tracked task minutes for the selected date. */
    public TrackedTasksResponse trackedTasks(Long employeeId, LocalDate requestedDate) {
        LocalDate today = companyPeriodResolver.resolve(DAILY, null).from();
        LocalDate date = requestedDate == null ? today : requestedDate;
        validateDate(date, today);
        return new TrackedTasksResponse(today, date, trackedTasks(employeeId, date, clock.instant()));
    }

    /** Sends one work report email synchronously without writing anything to any repository. */
    public void send(Long employeeId, EmployeeWorkReportSendRequest request) {
        LocalDate today = companyPeriodResolver.resolve(DAILY, null).from();
        LocalDate date = request.reportDate() == null ? today : request.reportDate();
        validateDate(date, today);
        String summary = validateSummary(request.summary());
        String tomorrowPlan = validateTomorrowPlan(request.tomorrowPlan());
        List<ValidatedItem> items = validateItems(request.items());

        if (!emailEnabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email is not enabled");
        }
        if (recipient == null || recipient.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Work report mailbox is not configured");
        }

        checkQuota(today);
        String guardKey = employeeId + ":" + date;
        Instant now = clock.instant();
        Instant existingGuard = inFlight.get(guardKey);
        if (existingGuard != null && existingGuard.isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "A report for this date is already being sent. Please wait a moment.");
        }

        EmployeeAccount employee = employeeAccountRepository.findById(employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Authenticated account no longer exists."));
        if (containsHeaderInjection(employee.getEmployeeCode())) {
            throw new WorkReportValidationException("Employee code contains invalid characters.");
        }
        List<TaskTimerRepository.DailyTaskTimerRow> timerRows = dailyTimerRows(employeeId, date, now);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, java.time.ZoneOffset.UTC);
        Map<String, Integer> tracked = trackedMinutesFrom(timerRows, nowUtc);
        Map<String, String> systemStatusByTitle = new LinkedHashMap<>();
        for (TaskTimerRepository.DailyTaskTimerRow row : timerRows) {
            if (row.getTitle() != null && row.getAssignmentStatus() != null) {
                systemStatusByTitle.putIfAbsent(row.getTitle(), row.getAssignmentStatus().name());
            }
        }
        WorkReportAttendanceReader.AttendanceData attendance = attendanceReader.read(employeeId, date, now);
        List<EmailTemplates.WorkReportItemLine> emailItems = new ArrayList<>();
        long totalMinutes = 0;
        for (ValidatedItem item : items) {
            emailItems.add(new EmailTemplates.WorkReportItemLine(
                    item.title(),
                    item.project(),
                    item.priority(),
                    ReportTextSanitizer.duration(item.minutes() * 60L),
                    item.status(),
                    systemStatusByTitle.get(item.title()),
                    item.note()
            ));
            totalMinutes += item.minutes();
        }
        EmailMessage message = emailTemplates.workReportEmail(new EmailTemplates.WorkReportEmailData(
                companyName,
                recipient,
                employee.getEmail(),
                employee.getFirstName() + " " + employee.getLastName(),
                employee.getEmployeeCode(),
                employee.getDepartment(),
                employee.getDesignation(),
                employee.getEmail(),
                date,
                attendanceReader.sentTime(now),
                new EmailTemplates.WorkReportAttendanceSection(
                        attendance.recorded(),
                        attendance.scheduleLabel(),
                        attendance.firstSignIn(),
                        attendance.lastSignOut(),
                        attendance.sessions(),
                        attendance.loginTime(),
                        attendance.breakTime(),
                        attendance.netWorkTime(),
                        attendance.lateBy(),
                        attendance.overtime()
                ),
                emailItems,
                ReportTextSanitizer.duration(totalMinutes * 60L),
                summary,
                tomorrowPlan
        ));

        inFlight.put(guardKey, now.plusSeconds(doubleSendGuardSeconds));
        try {
            emailSender.send(message);
            sentReportsByDay.computeIfAbsent(today, ignored -> new AtomicInteger()).incrementAndGet();
            log.info("Work report email employeeId={} reportDate={} outcome=SENT", employeeId, date);
        } catch (RuntimeException exception) {
            inFlight.remove(guardKey);
            // Never log the exception message, the report text or any content.
            log.warn("Work report email employeeId={} reportDate={} outcome=FAILED {} at {}",
                    employeeId, date, exception.getClass().getName(), topFrames(exception));
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Work report could not be sent. Please retry.");
        }
    }

    private void validateDate(LocalDate date, LocalDate today) {
        if (date.isAfter(today)) {
            throw new WorkReportValidationException("Report date cannot be in the future.");
        }
        if (date.isBefore(today.minusDays(maxAgeDays))) {
            throw new WorkReportValidationException(
                    "Report date cannot be older than " + maxAgeDays + " days.");
        }
    }

    private String validateSummary(String summary) {
        if (summary == null || summary.isBlank()) {
            throw new WorkReportValidationException("Summary is required.");
        }
        if (summary.length() > MAX_SUMMARY_LENGTH) {
            throw new WorkReportValidationException(
                    "Summary must not exceed " + MAX_SUMMARY_LENGTH + " characters.");
        }
        assertPrintable(summary, "Summary");
        return summary;
    }

    private String validateTomorrowPlan(String plan) {
        if (plan == null) {
            return "";
        }
        if (plan.length() > MAX_TOMORROW_PLAN_LENGTH) {
            throw new WorkReportValidationException(
                    "Tomorrow's plan must not exceed " + MAX_TOMORROW_PLAN_LENGTH + " characters.");
        }
        assertPrintable(plan, "Tomorrow's plan");
        return plan;
    }

    private List<ValidatedItem> validateItems(List<EmployeeWorkReportSendRequest.Item> items) {
        List<ValidatedItem> result = new ArrayList<>();
        if (items == null || items.isEmpty()) {
            return result;
        }
        if (items.size() > MAX_ITEMS) {
            throw new WorkReportValidationException("A report can have at most " + MAX_ITEMS + " items.");
        }
        for (EmployeeWorkReportSendRequest.Item item : items) {
            if (item == null) {
                throw new WorkReportValidationException("Each item needs a task title and status.");
            }
            String title = item.title() == null ? "" : item.title();
            if (title.isBlank() || title.length() > 240) {
                throw new WorkReportValidationException("Each item needs a task title (max 240 characters).");
            }
            String status = item.status();
            if (status == null || isUnknownStatus(status)) {
                throw new WorkReportValidationException(
                        "Item status must be one of COMPLETED, IN_PROGRESS, NOT_STARTED, BLOCKED.");
            }
            int minutes = item.minutes() == null ? 0 : item.minutes();
            if (minutes < 0 || minutes > MAX_MINUTES) {
                throw new WorkReportValidationException("Item minutes must be between 0 and " + MAX_MINUTES + ".");
            }
            String project = item.project() == null ? "" : item.project();
            if (project.length() > 160) {
                throw new WorkReportValidationException("Item project must not exceed 160 characters.");
            }
            String priority = item.priority() == null ? "" : item.priority();
            if (priority.length() > 16) {
                throw new WorkReportValidationException("Item priority must not exceed 16 characters.");
            }
            String note = item.note() == null ? "" : item.note();
            if (note.length() > 1000) {
                throw new WorkReportValidationException("Item note must not exceed 1000 characters.");
            }
            assertPrintable(title, "Item task title");
            assertPrintable(project, "Item project");
            assertPrintable(priority, "Item priority");
            assertPrintable(note, "Item note");
            result.add(new ValidatedItem(title, project, priority, minutes, note, status));
        }
        return result;
    }

    private boolean isUnknownStatus(String status) {
        for (EmployeeWorkReportSendRequest.ItemStatus allowed : EmployeeWorkReportSendRequest.ItemStatus.values()) {
            if (allowed.name().equals(status)) {
                return false;
            }
        }
        return true;
    }

    private void assertPrintable(String value, String field) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0x7F) {
                throw new WorkReportValidationException(field + " contains unsupported control characters.");
            }
        }
    }

    private boolean containsHeaderInjection(String value) {
        if (value == null) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private void checkQuota(LocalDate today) {
        LocalDateTime start = today.atStartOfDay();
        LocalDateTime end = today.plusDays(1).atStartOfDay();
        long sentByDispatcher = deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                NotificationChannel.EMAIL, NotificationDeliveryStatus.SENT, start, end);
        AtomicInteger counter = sentReportsByDay.get(today);
        long sentReports = counter == null ? 0 : counter.get();
        if (sentByDispatcher + sentReports >= dailyLimit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Daily email limit reached. Please try again tomorrow.");
        }
    }

    private List<TaskTimerRepository.DailyTaskTimerRow> dailyTimerRows(
            Long employeeId, LocalDate date, Instant now
    ) {
        CompanyPeriodResolver.ReportPeriodRange range = companyPeriodResolver.resolve(DAILY, date);
        return taskTimerRepository.findDailyTimerRows(
                employeeId, range.fromUtcInclusive(), range.toUtcExclusive());
    }

    private Map<String, Integer> trackedMinutesFrom(
            List<TaskTimerRepository.DailyTaskTimerRow> rows, LocalDateTime nowUtc
    ) {
        Map<String, Integer> totals = new LinkedHashMap<>();
        for (TaskTimerRepository.DailyTaskTimerRow row : rows) {
            String title = row.getTitle() == null ? "Untitled task" : row.getTitle();
            LocalDateTime end = row.getEndedAtUtc() == null ? nowUtc : row.getEndedAtUtc();
            long seconds = Duration.between(row.getStartedAtUtc(), end).toSeconds();
            if (seconds > 0) {
                totals.merge(title, (int) Math.round(seconds / 60.0), Integer::sum);
            }
        }
        return totals;
    }

    private List<TrackedTasksResponse.TrackedTask> trackedTasks(Long employeeId, LocalDate date, Instant now) {
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, java.time.ZoneOffset.UTC);
        Map<Long, TrackedTasksResponse.TrackedTask> byAssignment = new LinkedHashMap<>();
        for (TaskTimerRepository.DailyTaskTimerRow row : dailyTimerRows(employeeId, date, now)) {
            String title = row.getTitle() == null ? "Untitled task" : row.getTitle();
            LocalDateTime end = row.getEndedAtUtc() == null ? nowUtc : row.getEndedAtUtc();
            long seconds = Duration.between(row.getStartedAtUtc(), end).toSeconds();
            if (seconds <= 0) {
                continue;
            }
            int minutes = (int) Math.round(seconds / 60.0);
            Long key = row.getAssignmentId();
            byAssignment.merge(key == null ? title.hashCode() : key,
                    new TrackedTasksResponse.TrackedTask(
                            title, row.getProjectName(),
                            row.getPriority() == null ? null : row.getPriority().name(),
                            row.getAssignmentStatus() == null ? null : row.getAssignmentStatus().name(),
                            key, minutes),
                    (current, fresh) -> new TrackedTasksResponse.TrackedTask(
                            current.title(), current.project(), current.priority(),
                            current.systemStatus(), current.assignmentId(),
                            current.minutes() + fresh.minutes()));
        }
        return List.copyOf(byAssignment.values());
    }

    private String topFrames(RuntimeException exception) {
        StackTraceElement[] frames = exception.getStackTrace();
        StringBuilder result = new StringBuilder();
        int count = Math.min(MAX_LOG_FRAMES, frames.length);
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                result.append(" <- ");
            }
            StackTraceElement frame = frames[i];
            result.append(frame.getClassName()).append('.')
                    .append(frame.getMethodName()).append(':')
                    .append(frame.getLineNumber());
        }
        return result.toString();
    }

    private record ValidatedItem(
            String title, String project, String priority, int minutes,
            String note, String status
    ) {
    }
}
