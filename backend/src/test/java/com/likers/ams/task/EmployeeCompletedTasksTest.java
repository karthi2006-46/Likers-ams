package com.likers.ams.task;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.task.api.EmployeeCompletedTaskDetailsResponse;
import com.likers.ams.task.api.EmployeeCompletedTaskResponse;
import com.likers.ams.task.api.TaskPageResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeCompletedTasksTest {
    private static final Long EMPLOYEE_A = 42L;
    private static final Long EMPLOYEE_B = 99L;
    private static final Long ADMIN_ID = 8L;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-09T10:00:00Z"), ZoneOffset.UTC);

    @Mock private TaskRepository taskRepository;
    @Mock private TaskAssignmentRepository taskAssignmentRepository;
    @Mock private TaskExtensionRequestRepository taskExtensionRequestRepository;
    @Mock private TaskCommentRepository taskCommentRepository;
    @Mock private TaskTimerRepository taskTimerRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private com.likers.ams.notification.NotificationService notificationService;

    private TaskManagementService service;
    private EmployeeAccount employeeA;
    private EmployeeAccount admin;

    @BeforeEach
    void setUp() {
        employeeA = account(EMPLOYEE_A, EmployeeRole.EMPLOYEE);
        admin = account(ADMIN_ID, EmployeeRole.ADMIN);
        service = new TaskManagementService(
                taskRepository, taskAssignmentRepository, taskExtensionRequestRepository,
                taskCommentRepository, taskTimerRepository, employeeAccountRepository,
                auditLogService, notificationService, CLOCK, "Asia/Kolkata",
                new CompanyPeriodResolver(CLOCK, "Asia/Kolkata"));
    }

    @Test
    void weeklyPeriodStartsOnMondayInCompanyTimeAndReturnsOnlyCallersCompletedRows() {
        // Wednesday 2026-12-09 -> Monday 2026-12-07 00:00 IST .. Sunday 2026-12-13 00:00 IST
        stubCompletedPage(List.of(
                completedAssignment(901L, employeeA, "2026-12-09T10:30:00"),
                completedAssignment(902L, employeeA, "2026-12-08T10:30:00")
        ));

        TaskPageResponse<EmployeeCompletedTaskResponse> result = service.employeeCompletedTasks(
                EMPLOYEE_A, AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 9),
                PageRequest.of(0, 20));

        ArgumentCaptor<LocalDateTime> from = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> to = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(taskAssignmentRepository).findCompletedByEmployeeInPeriod(
                eq(EMPLOYEE_A), from.capture(), to.capture(), any(Pageable.class));
        assertThat(from.getValue()).isEqualTo(LocalDateTime.of(2026, 12, 6, 18, 30));
        assertThat(to.getValue()).isEqualTo(LocalDateTime.of(2026, 12, 13, 18, 30));
        assertThat(result.content()).extracting(EmployeeCompletedTaskResponse::assignmentId)
                .containsExactly(901L, 902L);
        assertThat(result.content().get(0).completedByName()).isEqualTo("Grace Hopper");
        assertThat(result.content().get(0).completedAtUtc())
                .isEqualTo(LocalDateTime.of(2026, 12, 9, 10, 30));
    }

    @Test
    void monthlyPeriodEndsAtMonthEndAndYearlySupportsLeapYear() {
        stubCompletedPage(List.of());
        service.employeeCompletedTasks(EMPLOYEE_A, AttendanceReportPeriod.MONTHLY,
                LocalDate.of(2026, 12, 9), PageRequest.of(0, 20));
        verify(taskAssignmentRepository).findCompletedByEmployeeInPeriod(
                eq(EMPLOYEE_A), eq(LocalDateTime.of(2026, 11, 30, 18, 30)),
                eq(LocalDateTime.of(2026, 12, 31, 18, 30)), any(Pageable.class));

        service.employeeCompletedTasks(EMPLOYEE_A, AttendanceReportPeriod.YEARLY,
                LocalDate.of(2028, 2, 29), PageRequest.of(0, 20));
        verify(taskAssignmentRepository).findCompletedByEmployeeInPeriod(
                eq(EMPLOYEE_A), eq(LocalDateTime.of(2027, 12, 31, 18, 30)),
                eq(LocalDateTime.of(2028, 12, 31, 18, 30)), any(Pageable.class));
    }

    @Test
    void sortIsCompletedAtDescendingWithStableIdTiebreaker() {
        stubCompletedPage(List.of());

        service.employeeCompletedTasks(EMPLOYEE_A, AttendanceReportPeriod.DAILY,
                LocalDate.of(2026, 12, 9), PageRequest.of(0, 20, Sort.by(Sort.Order.asc("title"))));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(taskAssignmentRepository).findCompletedByEmployeeInPeriod(
                eq(EMPLOYEE_A), any(), any(), pageable.capture());
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("completedAtUtc"), Sort.Order.desc("id")));
    }

    @Test
    void invalidPageOrSizeIsRejected() {
        assertThatThrownBy(() -> service.employeeCompletedTasks(
                EMPLOYEE_A, AttendanceReportPeriod.DAILY, null, PageRequest.of(0, 200)))
                .isInstanceOf(TaskValidationException.class);
        verifyNoInteractions(taskAssignmentRepository);
    }

    @Test
    void detailsReturnsCommentsTimerSegmentsAndOnlyCallersExtensionHistory() {
        TaskAssignment own = completedAssignment(901L, employeeA, "2026-12-09T10:30:00");
        when(taskAssignmentRepository.findByIdAndEmployee_Id(901L, EMPLOYEE_A))
                .thenReturn(Optional.of(own));
        when(taskExtensionRequestRepository.findByTaskAssignment_IdOrderByRequestedAtUtcAsc(901L))
                .thenReturn(List.of(
                        extension(employeeA, TaskExtensionStatus.APPROVED, "Need more time", "Approved",
                                LocalDateTime.of(2026, 12, 8, 10, 0),
                                LocalDateTime.of(2026, 12, 8, 12, 0)),
                        extension(account(EMPLOYEE_B, EmployeeRole.EMPLOYEE),
                                TaskExtensionStatus.REJECTED, "Other employee", "No",
                                LocalDateTime.of(2026, 12, 8, 11, 0),
                                LocalDateTime.of(2026, 12, 8, 12, 0))
                ));
        when(taskCommentRepository.findByTaskAssignment_IdOrderByCreatedAtUtcDesc(901L))
                .thenReturn(List.of(comment("Ready for review", LocalDateTime.of(2026, 12, 9, 10, 0))));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(901L))
                .thenReturn(List.of(
                        timer(LocalDateTime.of(2026, 12, 9, 8, 0), LocalDateTime.of(2026, 12, 9, 9, 30)),
                        timer(LocalDateTime.of(2026, 12, 9, 10, 0), LocalDateTime.of(2026, 12, 9, 10, 30))
                ));

        EmployeeCompletedTaskDetailsResponse details = service.employeeCompletedTaskDetails(EMPLOYEE_A, 901L);

        assertThat(details.task().assignmentId()).isEqualTo(901L);
        assertThat(details.task().totalWorkedSeconds()).isEqualTo(5400 + 1800);
        assertThat(details.task().adminNote()).isEqualTo("Well done");
        assertThat(details.task().extensionRequests()).singleElement().satisfies(extension -> {
            assertThat(extension.status()).isEqualTo(TaskExtensionStatus.APPROVED);
            assertThat(extension.reason()).isEqualTo("Need more time");
            assertThat(extension.reviewerReason()).isEqualTo("Approved");
            assertThat(extension.requestedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 8, 10, 0));
            assertThat(extension.reviewedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 8, 12, 0));
        });
        assertThat(details.comments()).singleElement().satisfies(comment -> {
            assertThat(comment.commentText()).isEqualTo("Ready for review");
            assertThat(comment.createdAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 9, 10, 0));
        });
        assertThat(details.timerSegments()).hasSize(2);
        assertThat(details.timerSegments().get(0).durationSeconds()).isEqualTo(5400);
    }

    @Test
    void detailsReturnsNotFoundForAnotherEmployeesAssignmentOrWaitingAssignment() {
        when(taskAssignmentRepository.findByIdAndEmployee_Id(901L, EMPLOYEE_A))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.employeeCompletedTaskDetails(EMPLOYEE_A, 901L))
                .isInstanceOf(TaskNotFoundException.class);

        TaskAssignment waiting = completedAssignment(902L, employeeA, "2026-12-09T10:30:00");
        waiting.setCompletedAtUtc(null); // waiting for admin check
        when(taskAssignmentRepository.findByIdAndEmployee_Id(902L, EMPLOYEE_A))
                .thenReturn(Optional.of(waiting));
        assertThatThrownBy(() -> service.employeeCompletedTaskDetails(EMPLOYEE_A, 902L))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void legacyArchivedRowsAreIncludedThroughTheirBackfilledCompletedAtUtc() {
        TaskAssignment archived = completedAssignment(903L, employeeA, "2026-12-09T10:30:00");
        archived.getTask().setArchived(true);
        stubCompletedPage(List.of(archived));

        TaskPageResponse<EmployeeCompletedTaskResponse> result = service.employeeCompletedTasks(
                EMPLOYEE_A, AttendanceReportPeriod.DAILY, LocalDate.of(2026, 12, 9),
                PageRequest.of(0, 20));

        assertThat(result.content()).singleElement().satisfies(row -> {
            assertThat(row.archived()).isTrue();
            assertThat(row.completedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 9, 10, 30));
        });
    }

    private void stubCompletedPage(List<TaskAssignment> assignments) {
        when(taskAssignmentRepository.findCompletedByEmployeeInPeriod(
                eq(EMPLOYEE_A), any(), any(), any()))
                .thenReturn(new PageImpl<>(assignments, PageRequest.of(0, 20), assignments.size()));
        org.mockito.Mockito.lenient().when(
                taskExtensionRequestRepository.findByTaskAssignment_IdOrderByRequestedAtUtcAsc(any()))
                .thenReturn(List.of());
        org.mockito.Mockito.lenient().when(
                taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());
    }

    private TaskAssignment completedAssignment(Long id, EmployeeAccount employee, String completedAtUtc) {
        Task task = new Task();
        task.setId(44L);
        task.setTitle("Release notes");
        task.setDescription("Write the notes");
        task.setProjectName("AMS");
        task.setPriority(TaskPriority.MEDIUM);
        task.setDueOn(LocalDate.of(2026, 12, 10));
        task.setRecurrence(TaskRecurrence.NONE);
        task.setArchived(false);
        task.setCreatedBy(admin);
        task.setCreatedAtUtc(LocalDateTime.of(2026, 12, 1, 0, 0));
        task.setUpdatedAtUtc(LocalDateTime.of(2026, 12, 1, 0, 0));

        TaskAssignment assignment = new TaskAssignment();
        assignment.setId(id);
        assignment.setTask(task);
        assignment.setEmployee(employee);
        assignment.setTaskTitleSnapshot("Release notes");
        assignment.setScheduledFor(LocalDate.of(2026, 12, 9));
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setAssignedBy(admin);
        assignment.setAssignedAtUtc(LocalDateTime.of(2026, 12, 1, 0, 0));
        assignment.setUpdatedAtUtc(LocalDateTime.parse(completedAtUtc));
        assignment.setCompletedAtUtc(LocalDateTime.parse(completedAtUtc));
        assignment.setCompletedBy(admin);
        assignment.setAdminNote("Well done");
        return assignment;
    }

    private TaskExtensionRequest extension(
            EmployeeAccount employee,
            TaskExtensionStatus status,
            String reason,
            String reviewerReason,
            LocalDateTime requestedAtUtc,
            LocalDateTime reviewedAtUtc
    ) {
        TaskExtensionRequest request = new TaskExtensionRequest();
        request.setEmployee(employee);
        request.setStatus(status);
        request.setReason(reason);
        request.setReviewerReason(reviewerReason);
        request.setRequestedAtUtc(requestedAtUtc);
        request.setReviewedAtUtc(reviewedAtUtc);
        return request;
    }

    private TaskComment comment(String text, LocalDateTime createdAtUtc) {
        TaskComment comment = new TaskComment();
        comment.setCommentText(text);
        comment.setCreatedAtUtc(createdAtUtc);
        return comment;
    }

    private TaskTimer timer(LocalDateTime startedAtUtc, LocalDateTime endedAtUtc) {
        TaskTimer timer = new TaskTimer();
        timer.setStartedAtUtc(startedAtUtc);
        timer.setEndedAtUtc(endedAtUtc);
        return timer;
    }

    private EmployeeAccount account(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        if (role == EmployeeRole.ADMIN) {
            account.setFirstName("Grace");
            account.setLastName("Hopper");
        } else {
            account.setFirstName("Ada");
            account.setLastName("Lovelace");
        }
        return account;
    }
}
