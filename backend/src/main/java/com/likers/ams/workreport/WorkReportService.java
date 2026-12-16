package com.likers.ams.workreport;

import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.settings.BusinessSettings;
import com.likers.ams.workreport.api.WorkReportResponse;
import com.likers.ams.workreport.api.WorkReportSaveRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Daily work report (Policy section 8). One per employee per company-local day.
 * Editable until the Business Settings lock time (unset = always editable).
 */
@Service
public class WorkReportService {
    private final WorkReportRepository workReportRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final BusinessSettings businessSettings;
    private final NotificationService notificationService;
    private final com.likers.ams.audit.AuditLogService auditLogService;
    private final Clock clock;
    private final String companyTimeZone;

    public WorkReportService(
            WorkReportRepository workReportRepository,
            EmployeeAccountRepository employeeAccountRepository,
            BusinessSettings businessSettings,
            NotificationService notificationService,
            com.likers.ams.audit.AuditLogService auditLogService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.workReportRepository = workReportRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.businessSettings = businessSettings;
        this.notificationService = notificationService;
        this.auditLogService = auditLogService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Transactional(readOnly = true)
    public WorkReportResponse today(Long employeeId) {
        LocalDate today = today();
        return workReportRepository.findByEmployee_IdAndReportDate(employeeId, today)
                .map(report -> WorkReportResponse.from(report, isEditable(report)))
                .orElseGet(() -> WorkReportResponse.empty(employeeId, today));
    }

    @Transactional
    public WorkReportResponse saveToday(Long employeeId, WorkReportSaveRequest request) {
        WorkReport report = findOrCreateDraft(employeeId);
        ensureEditable(report);
        applyContent(report, request);
        report.setUpdatedAtUtc(utcNow());
        WorkReport saved = workReportRepository.saveAndFlush(report);
        return WorkReportResponse.from(saved, true);
    }

    /** Admin-only edit of a locked or submitted report, with a mandatory reason. */
    @Transactional
    public WorkReportResponse adminOverride(
            Long reportId,
            WorkReportSaveRequest request,
            Long actorId,
            String reason
    ) {
        if (reason == null || reason.isBlank()) {
            throw new WorkReportValidationException("A reason is required.");
        }
        WorkReport report = workReportRepository.findByIdForUpdate(reportId)
                .orElseThrow(() -> new WorkReportValidationException("Work report not found: " + reportId));
        java.util.Map<String, Object> before = snapshot(report);
        applyContent(report, request);
        report.setUpdatedAtUtc(utcNow());
        WorkReport saved = workReportRepository.saveAndFlush(report);
        java.util.Map<String, Object> after = snapshot(saved);
        auditLogService.record(
                actorId,
                "WORK_REPORT_EDITED_BY_ADMIN",
                "WORK_REPORT",
                reportId.toString(),
                before,
                after,
                reason
        );
        notificationService.notifyEmployee(
                saved.getEmployee().getId(),
                "REPORT",
                "Work report changed",
                "An admin changed your work report for " + saved.getReportDate() + ": " + reason,
                "WORK_REPORT_ADMIN_EDIT:" + saved.getId() + ":" + Integer.toHexString(after.hashCode())
        );
        return WorkReportResponse.from(saved, isEditable(saved));
    }

    private void applyContent(WorkReport report, WorkReportSaveRequest request) {
        report.setSummary(sanitize(request.summary(), 2000));
        report.setBlockers(sanitize(request.blockers(), 2000));
        report.getItems().clear();
        if (request.items() != null) {
            for (WorkReportSaveRequest.WorkReportItemRequest item : request.items()) {
                WorkReportItem entity = new WorkReportItem();
                entity.setWorkReport(report);
                entity.setTaskDescription(sanitize(item.taskDescription(), 1000));
                entity.setProjectName(sanitize(item.projectName(), 160));
                entity.setMinutesSpent(item.minutesSpent());
                report.getItems().add(entity);
            }
        }
    }

    private java.util.Map<String, Object> snapshot(WorkReport report) {
        java.util.Map<String, Object> values = new java.util.LinkedHashMap<>();
        values.put("employeeId", report.getEmployee().getId());
        values.put("reportDate", report.getReportDate());
        values.put("summary", report.getSummary());
        values.put("blockers", report.getBlockers());
        values.put("status", report.getStatus().name());
        values.put("items", report.getItems().stream()
                .map(item -> java.util.Map.of(
                        "taskDescription", String.valueOf(item.getTaskDescription()),
                        "minutesSpent", item.getMinutesSpent()))
                .toList());
        return values;
    }

    @Transactional
    public WorkReportResponse submitToday(Long employeeId) {
        WorkReport report = findOrCreateDraft(employeeId);
        ensureEditable(report);
        if (report.getSummary() == null || report.getSummary().isBlank()) {
            throw new WorkReportValidationException("A summary is required before submitting.");
        }
        report.setStatus(WorkReportStatus.SUBMITTED);
        report.setSubmittedAtUtc(utcNow());
        report.setUpdatedAtUtc(utcNow());
        WorkReport saved = workReportRepository.saveAndFlush(report);
        notificationService.notifyEmployee(
                employeeId,
                "REPORT",
                "Work report submitted",
                "Your work report for " + saved.getReportDate() + " was submitted.",
                "WORK_REPORT_SUBMITTED:" + saved.getId()
        );
        return WorkReportResponse.from(saved, false);
    }

    @Transactional(readOnly = true)
    public Page<WorkReportResponse> history(
            Long employeeId,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    ) {
        LocalDate end = to == null ? today() : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end)) {
            throw new WorkReportValidationException("The report date range is invalid.");
        }
        return workReportRepository
                .findByEmployee_IdAndReportDateBetweenOrderByReportDateDesc(employeeId, start, end, pageable)
                .map(report -> WorkReportResponse.from(report, isEditable(report)));
    }

    @Transactional(readOnly = true)
    public Page<WorkReportResponse> adminList(LocalDate date, Long employeeId, Pageable pageable) {
        Page<WorkReport> reports;
        if (employeeId != null) {
            reports = date == null
                    ? workReportRepository.findByEmployee_IdAndReportDateBetweenOrderByReportDateDesc(
                            employeeId, LocalDate.of(1970, 1, 1), LocalDate.of(9999, 12, 31), pageable)
                    : workReportRepository.findByReportDateAndEmployee_Id(date, employeeId, pageable);
        } else if (date != null) {
            reports = workReportRepository.findByReportDateOrderByEmployee_EmployeeCodeAsc(date, pageable);
        } else {
            reports = workReportRepository.findAll(pageable);
        }
        return reports.map(report -> WorkReportResponse.from(report, isEditable(report)));
    }

    private WorkReport findOrCreateDraft(Long employeeId) {
        LocalDate today = today();
        Optional<WorkReport> existing =
                workReportRepository.findByEmployee_IdAndReportDate(employeeId, today);
        if (existing.isPresent()) {
            WorkReport report = existing.get();
            if (report.getStatus() == WorkReportStatus.SUBMITTED) {
                throw new WorkReportConflictException("Today's work report has already been submitted.");
            }
            return report;
        }
        WorkReport report = new WorkReport();
        report.setEmployee(employeeAccountRepository.getReferenceById(employeeId));
        report.setReportDate(today);
        report.setStatus(WorkReportStatus.DRAFT);
        report.setItems(new ArrayList<>());
        report.setCreatedAtUtc(utcNow());
        report.setUpdatedAtUtc(utcNow());
        return report;
    }

    private void ensureEditable(WorkReport report) {
        if (!isEditable(report)) {
            throw new WorkReportConflictException(
                    "The work report is locked for today. Contact an admin for an audited change.");
        }
    }

    private boolean isEditable(WorkReport report) {
        if (report.getStatus() == WorkReportStatus.SUBMITTED) {
            return false;
        }
        Optional<LocalTime> lockTime = businessSettings.workReportLockTime();
        if (lockTime.isEmpty()) {
            return true;
        }
        LocalTime nowLocal = LocalTime.ofInstant(clock.instant(), ZoneId.of(companyTimeZone));
        return nowLocal.isBefore(lockTime.get());
    }

    private String sanitize(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String cleaned = value
                .replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "")
                .trim();
        if (cleaned.length() > maxLength) {
            throw new WorkReportValidationException("Text exceeds " + maxLength + " characters.");
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of(companyTimeZone));
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
