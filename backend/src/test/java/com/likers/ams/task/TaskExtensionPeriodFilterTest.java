package com.likers.ams.task;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Regression test for the Approvals extension period filter (Daily, Weekly, Monthly). */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:extensionperiod;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class TaskExtensionPeriodFilterTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 9, 12, 0);
    private final CompanyPeriodResolver resolver = new CompanyPeriodResolver(
            Clock.fixed(Instant.parse("2026-12-09T04:00:00Z"), ZoneOffset.UTC),
            "Asia/Kolkata");

    @Autowired private TaskExtensionRequestRepository requestRepository;
    @Autowired private TaskAssignmentRepository assignmentRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private EmployeeAccountRepository employeeAccountRepository;

    private EmployeeAccount employee;
    private Long mondayId;
    private Long wednesdayId;
    private Long previousMonthId;

    @BeforeEach
    void setUp() {
        employee = account();
        TaskAssignment assignment = assignment();
        // 2026-12-07 is Monday, 2026-12-09 is Wednesday (company timezone Asia/Kolkata).
        mondayId = request(assignment, LocalDateTime.of(2026, 12, 7, 4, 0));
        wednesdayId = request(assignment, LocalDateTime.of(2026, 12, 9, 4, 0));
        previousMonthId = request(assignment, LocalDateTime.of(2026, 11, 20, 4, 0));
    }

    @Test
    void dailyReturnsOnlyRequestsCreatedOnTheAnchorCompanyDay() {
        var range = resolver.resolve(AttendanceReportPeriod.DAILY, LocalDate.of(2026, 12, 9));

        assertThat(requestIds(range)).containsExactly(wednesdayId)
                .doesNotContain(mondayId, previousMonthId);
    }

    @Test
    void weeklyReturnsMondayThroughSundayRequests() {
        var range = resolver.resolve(AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 9));

        assertThat(requestIds(range)).containsExactlyInAnyOrder(mondayId, wednesdayId)
                .doesNotContain(previousMonthId);
    }

    @Test
    void monthlyReturnsOnlyRequestsWithinTheAnchorMonth() {
        var range = resolver.resolve(AttendanceReportPeriod.MONTHLY, LocalDate.of(2026, 12, 9));

        assertThat(requestIds(range)).containsExactlyInAnyOrder(mondayId, wednesdayId)
                .doesNotContain(previousMonthId);
    }

    private List<Long> requestIds(CompanyPeriodResolver.ReportPeriodRange range) {
        range.validate();
        return requestRepository.findAdminInRange(
                        range.fromUtcInclusive(),
                        range.toUtcExclusive(),
                        PageRequest.of(0, 100))
                .getContent().stream().map(TaskExtensionRequest::getId).toList();
    }

    private TaskAssignment assignment() {
        Task task = new Task();
        task.setTitle("Prepare release notes");
        task.setPriority(TaskPriority.MEDIUM);
        task.setRecurrence(TaskRecurrence.NONE);
        task.setCreatedBy(employee);
        task.setCreatedAtUtc(NOW);
        task.setUpdatedAtUtc(NOW);
        task = taskRepository.saveAndFlush(task);

        TaskAssignment assignment = new TaskAssignment();
        assignment.setTask(task);
        assignment.setEmployee(employee);
        assignment.setTaskTitleSnapshot(task.getTitle());
        assignment.setScheduledFor(LocalDate.of(2026, 12, 1));
        assignment.setStatus(TaskAssignmentStatus.IN_PROGRESS);
        assignment.setAssignedBy(employee);
        assignment.setAssignedAtUtc(NOW);
        assignment.setUpdatedAtUtc(NOW);
        return assignmentRepository.saveAndFlush(assignment);
    }

    private Long request(TaskAssignment assignment, LocalDateTime requestedAt) {
        TaskExtensionRequest request = new TaskExtensionRequest();
        request.setTaskAssignment(assignment);
        request.setEmployee(employee);
        request.setRequestedDays(2);
        request.setReason("Blocked");
        request.setStatus(TaskExtensionStatus.PENDING);
        request.setRequestedAtUtc(requestedAt);
        request.setUpdatedAtUtc(requestedAt);
        return requestRepository.saveAndFlush(request).getId();
    }

    private EmployeeAccount account() {
        EmployeeAccount account = new EmployeeAccount();
        account.setLoginId("employee-1");
        account.setEmployeeCode("EMP-42");
        account.setEmail("employee@example.com");
        account.setFirstName("Ada");
        account.setLastName("Lovelace");
        account.setDepartment("Engineering");
        account.setRole(EmployeeRole.EMPLOYEE);
        account.setPasswordHash("hash");
        account.setMustChangePassword(false);
        account.setActive(true);
        account.setCreatedAtUtc(NOW);
        account.setUpdatedAtUtc(NOW);
        return employeeAccountRepository.saveAndFlush(account);
    }
}
