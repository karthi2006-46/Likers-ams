package com.likers.ams.task;

import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the real tab JPQL against H2 so each tab's row selection is proven, not mocked.
 * Flyway is disabled and Hibernate creates the schema for this slice only.
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:tasktab;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class TaskAssignmentTabQueryTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 5, 12, 0);
    private static final LocalDate PERIOD_END = LocalDate.of(2026, 12, 5);
    private static final LocalDateTime FROM_UTC = LocalDateTime.of(2026, 12, 4, 18, 30);
    private static final LocalDateTime TO_UTC = LocalDateTime.of(2026, 12, 5, 18, 30);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);
    private static final PageRequest ALL = PageRequest.of(0, 100, Sort.by("id"));

    @Autowired private TaskAssignmentRepository taskAssignmentRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private EmployeeAccountRepository employeeAccountRepository;
    @Autowired private TaskTimerRepository taskTimerRepository;
    @Autowired private TaskExtensionRequestRepository taskExtensionRequestRepository;
    @Autowired private AttendanceSessionRepository attendanceSessionRepository;

    private EmployeeAccount admin;
    private EmployeeAccount employee;
    private EmployeeAccount otherEmployee;

    @BeforeEach
    void setUp() {
        admin = employeeAccountRepository.saveAndFlush(account("admin", EmployeeRole.ADMIN));
        employee = employeeAccountRepository.saveAndFlush(account("employee", EmployeeRole.EMPLOYEE));
        otherEmployee = employeeAccountRepository.saveAndFlush(account("other", EmployeeRole.EMPLOYEE));
    }

    @Test
    void eachTabSelectsExactlyItsStates() {
        Task future = task(LocalDate.of(2026, 12, 20));
        Task overdue = task(LocalDate.of(2026, 12, 1));

        TaskAssignment todoCarryOver = assignment(
                future, employee, TaskAssignmentStatus.TODO, LocalDate.of(2026, 12, 1), NOW);
        TaskAssignment todoFuture = assignment(
                future, employee, TaskAssignmentStatus.TODO, LocalDate.of(2026, 12, 10), NOW);
        TaskAssignment inProgress = assignment(
                future, employee, TaskAssignmentStatus.IN_PROGRESS, LocalDate.of(2026, 12, 1), NOW);
        TaskAssignment inProgressWithTimer = assignment(
                future, employee, TaskAssignmentStatus.IN_PROGRESS, LocalDate.of(2026, 12, 1), NOW);
        runningTimer(inProgressWithTimer, employee);
        TaskAssignment waiting = assignment(
                future, employee, TaskAssignmentStatus.DONE, LocalDate.of(2026, 12, 1),
                LocalDateTime.of(2026, 12, 5, 10, 0));
        TaskAssignment completed = assignment(
                future, employee, TaskAssignmentStatus.DONE, LocalDate.of(2026, 12, 1), NOW);
        completed.setCompletedAtUtc(LocalDateTime.of(2026, 12, 5, 9, 0));
        taskAssignmentRepository.saveAndFlush(completed);
        TaskAssignment extensionPending = assignment(
                future, employee, TaskAssignmentStatus.BLOCKED, LocalDate.of(2026, 12, 1), NOW);
        pendingExtension(extensionPending, employee, LocalDateTime.of(2026, 12, 5, 8, 0));
        TaskAssignment overdueTodo = assignment(
                overdue, employee, TaskAssignmentStatus.TODO, LocalDate.of(2026, 12, 1), NOW);
        TaskAssignment waitingOverdue = assignment(
                overdue, employee, TaskAssignmentStatus.DONE, LocalDate.of(2026, 12, 1),
                NOW);
        TaskAssignment cancelledOverdue = assignment(
                overdue, employee, TaskAssignmentStatus.CANCELLED, LocalDate.of(2026, 12, 1), NOW);
        assignment(future, otherEmployee, TaskAssignmentStatus.TODO, LocalDate.of(2026, 12, 1), NOW);

        assertThat(ids(taskAssignmentRepository.findInProgressTab(
                null, employee.getId(), PERIOD_END, ALL)))
                .containsExactlyInAnyOrder(
                        inProgress.getId(), inProgressWithTimer.getId(),
                        waiting.getId(), waitingOverdue.getId());

        assertThat(ids(taskAssignmentRepository.findExtensionAndDueTab(
                null, employee.getId(), FROM_UTC, TO_UTC, TODAY, ALL)))
                .containsExactlyInAnyOrder(extensionPending.getId(), overdueTodo.getId());

        assertThat(ids(taskAssignmentRepository.findPendingTab(
                null, employee.getId(), PERIOD_END, ALL)))
                .containsExactlyInAnyOrder(todoCarryOver.getId(), overdueTodo.getId())
                .doesNotContain(todoFuture.getId());

        assertThat(ids(taskAssignmentRepository.findCompletedInPeriod(FROM_UTC, TO_UTC, ALL)))
                .containsExactly(completed.getId());

        assertThat(cancelledOverdue.getId()).isNotNull();
    }

    @Test
    void completedListingRespectsThePeriodBoundariesAndLeapYear() {
        CompanyPeriodResolver resolver = new CompanyPeriodResolver(
                Clock.fixed(Instant.parse("2026-12-05T04:00:00Z"), ZoneOffset.UTC),
                "Asia/Kolkata");
        CompanyPeriodResolver.ReportPeriodRange week =
                resolver.resolve(AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 9));

        Task task = task(null);
        TaskAssignment atFrom = completed(
                task, employee, week.fromUtcInclusive());
        TaskAssignment inside = completed(
                task, employee, week.toUtcExclusive().minusSeconds(1));
        TaskAssignment atTo = completed(
                task, employee, week.toUtcExclusive());

        assertThat(ids(taskAssignmentRepository.findCompletedInPeriod(
                week.fromUtcInclusive(), week.toUtcExclusive(), ALL)))
                .containsExactlyInAnyOrder(atFrom.getId(), inside.getId())
                .doesNotContain(atTo.getId());

        CompanyPeriodResolver.ReportPeriodRange leapYear =
                resolver.resolve(AttendanceReportPeriod.YEARLY, LocalDate.of(2028, 2, 29));
        assertThat(leapYear.from()).isEqualTo(LocalDate.of(2028, 1, 1));
        assertThat(leapYear.to()).isEqualTo(LocalDate.of(2028, 12, 31));
        leapYear.validate();

        TaskAssignment startOfLeapYear = completed(
                task, employee, leapYear.fromUtcInclusive());
        TaskAssignment endOfLeapYear = completed(
                task, employee, leapYear.toUtcExclusive().minusSeconds(1));
        TaskAssignment nextYear = completed(
                task, employee, leapYear.toUtcExclusive());
        assertThat(ids(taskAssignmentRepository.findCompletedInPeriod(
                leapYear.fromUtcInclusive(), leapYear.toUtcExclusive(), ALL)))
                .contains(startOfLeapYear.getId(), endOfLeapYear.getId())
                .doesNotContain(nextYear.getId());
    }

    @Test
    void employeeScopeNeverReturnsAnotherEmployeesRows() {
        Task task = task(LocalDate.of(2026, 12, 20));
        TaskAssignment mine = assignment(
                task, employee, TaskAssignmentStatus.TODO, LocalDate.of(2026, 12, 1), NOW);
        TaskAssignment theirs = assignment(
                task, otherEmployee, TaskAssignmentStatus.TODO, LocalDate.of(2026, 12, 1), NOW);

        assertThat(ids(taskAssignmentRepository.findPendingTab(
                null, employee.getId(), PERIOD_END, ALL)))
                .containsExactly(mine.getId())
                .doesNotContain(theirs.getId());

        assertThat(ids(taskAssignmentRepository.findPendingTab(
                task.getId(), null, PERIOD_END, ALL)))
                .containsExactlyInAnyOrder(mine.getId(), theirs.getId());
    }

    private List<Long> ids(Page<TaskAssignment> page) {
        return page.getContent().stream().map(TaskAssignment::getId).toList();
    }

    private Task task(LocalDate dueOn) {
        Task task = new Task();
        task.setTitle("Task");
        task.setPriority(TaskPriority.MEDIUM);
        task.setRecurrence(TaskRecurrence.NONE);
        task.setDueOn(dueOn);
        task.setArchived(false);
        task.setCreatedBy(admin);
        task.setCreatedAtUtc(NOW);
        task.setUpdatedAtUtc(NOW);
        return taskRepository.saveAndFlush(task);
    }

    private TaskAssignment assignment(
            Task task,
            EmployeeAccount owner,
            TaskAssignmentStatus status,
            LocalDate scheduledFor,
            LocalDateTime updatedAt
    ) {
        TaskAssignment assignment = new TaskAssignment();
        assignment.setTask(task);
        assignment.setEmployee(owner);
        assignment.setTaskTitleSnapshot(task.getTitle());
        assignment.setScheduledFor(scheduledFor);
        assignment.setStatus(status);
        assignment.setAssignedBy(admin);
        assignment.setAssignedAtUtc(NOW);
        assignment.setUpdatedAtUtc(updatedAt);
        return taskAssignmentRepository.saveAndFlush(assignment);
    }

    private TaskAssignment completed(Task task, EmployeeAccount owner, LocalDateTime completedAtUtc) {
        TaskAssignment assignment = assignment(
                task, owner, TaskAssignmentStatus.DONE, LocalDate.of(2026, 12, 1), NOW);
        assignment.setCompletedAtUtc(completedAtUtc);
        assignment.setCompletedBy(admin);
        return taskAssignmentRepository.saveAndFlush(assignment);
    }

    private void runningTimer(TaskAssignment assignment, EmployeeAccount owner) {
        AttendanceSession session = new AttendanceSession();
        session.setEmployee(owner);
        session.setWorkday(LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(NOW.minusHours(2));
        session.setTimezoneId("Asia/Kolkata");
        session.setClockInSource("TEST");
        session.setNeedsReview(false);
        session.setCreatedAtUtc(NOW.minusHours(2));
        session.setUpdatedAtUtc(NOW.minusHours(2));
        AttendanceSession savedSession = attendanceSessionRepository.saveAndFlush(session);

        TaskTimer timer = new TaskTimer();
        timer.setTaskAssignment(assignment);
        timer.setEmployee(owner);
        timer.setAttendanceSession(savedSession);
        timer.setStartedAtUtc(NOW.minusMinutes(30));
        timer.setCreatedAtUtc(NOW.minusMinutes(30));
        taskTimerRepository.saveAndFlush(timer);
    }

    private void pendingExtension(
            TaskAssignment assignment,
            EmployeeAccount owner,
            LocalDateTime requestedAt
    ) {
        TaskExtensionRequest request = new TaskExtensionRequest();
        request.setTaskAssignment(assignment);
        request.setEmployee(owner);
        request.setRequestedDays(2);
        request.setReason("Blocked");
        request.setStatus(TaskExtensionStatus.PENDING);
        request.setRequestedAtUtc(requestedAt);
        request.setUpdatedAtUtc(requestedAt);
        taskExtensionRequestRepository.saveAndFlush(request);
    }

    private EmployeeAccount account(String suffix, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setLoginId(suffix);
        account.setEmployeeCode("CODE-" + suffix);
        account.setEmail(suffix + "@example.com");
        account.setFirstName("Test");
        account.setLastName(suffix);
        account.setRole(role);
        account.setPasswordHash("hash");
        account.setMustChangePassword(false);
        account.setActive(true);
        account.setCreatedAtUtc(NOW);
        account.setUpdatedAtUtc(NOW);
        return account;
    }
}
