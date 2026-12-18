package com.likers.ams.workreport;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.settings.BusinessSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Work report reminders and the single daily admin digest (Policy section 8).
 * Times come from Business Settings; when unset no reminder is sent. Keys are
 * stable (REPORT_DUE:employee:date, REPORT_DIGEST:date), so running twice is a no-op.
 */
@Service
public class WorkReportReminderService {
    private final WorkReportRepository workReportRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final BusinessSettings businessSettings;
    private final NotificationService notificationService;
    private final Clock clock;
    private final String companyTimeZone;

    public WorkReportReminderService(
            WorkReportRepository workReportRepository,
            EmployeeAccountRepository employeeAccountRepository,
            BusinessSettings businessSettings,
            NotificationService notificationService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.workReportRepository = workReportRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.businessSettings = businessSettings;
        this.notificationService = notificationService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Scheduled(cron = "${ams.work-report.reminder-cron:0 */5 * * * *}")
    @Transactional
    public void remind() {
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(clock.instant(), zone);
        LocalDate date = nowLocal.toLocalDate();

        Optional<LocalTime> reminderTime = businessSettings.workReportReminderTime();
        if (reminderTime.isPresent() && !nowLocal.toLocalTime().isBefore(reminderTime.get())) {
            sendReminders(date);
        }
        Optional<LocalTime> digestTime = businessSettings.workReportDigestTime();
        if (digestTime.isPresent() && !nowLocal.toLocalTime().isBefore(digestTime.get())) {
            sendDigest(date);
        }
    }

    /** Reminder for EMPLOYEE accounts without a submitted report. Admins are never reminded. */
    private void sendReminders(LocalDate date) {
        int page = 0;
        Page<EmployeeAccount> employees;
        do {
            employees = employeeAccountRepository.findByRoleAndActiveTrue(
                    EmployeeRole.EMPLOYEE, PageRequest.of(page++, 200));
            for (EmployeeAccount employee : employees) {
                if (workReportRepository.existsByEmployee_IdAndReportDateAndStatus(
                        employee.getId(), date, WorkReportStatus.SUBMITTED)) {
                    continue;
                }
                notificationService.notifyEmployee(
                        employee.getId(),
                        "REPORT",
                        "Daily work report due",
                        "Submit your work report for " + date + ".",
                        "REPORT_DUE:" + employee.getId() + ":" + date
                );
            }
        } while (employees.hasNext());
    }

    /** One digest per admin per day, only when the digest time is configured. */
    private void sendDigest(LocalDate date) {
        long submitted = workReportRepository.countByReportDateAndStatus(date, WorkReportStatus.SUBMITTED);
        for (EmployeeAccount admin : employeeAccountRepository
                .findByRoleAndActiveTrue(EmployeeRole.ADMIN, PageRequest.of(0, 100))
                .getContent()) {
            notificationService.notifyEmployee(
                    admin.getId(),
                    "REPORT",
                    "Work report digest",
                    "Work reports for " + date + ": " + submitted + " submitted.",
                    "REPORT_DIGEST:" + date
            );
        }
    }
}
