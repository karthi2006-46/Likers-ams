package com.likers.ams.task;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.task.api.AdminTaskResponse;
import com.likers.ams.task.api.TaskAssignmentRequest;
import com.likers.ams.task.api.TaskAssignmentResponse;
import com.likers.ams.task.api.TaskCommentResponse;
import com.likers.ams.task.api.TaskDefinitionRequest;
import com.likers.ams.task.api.TaskResponse;
import com.likers.ams.task.api.TaskTimerResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskManagementServiceTest {
    private static final Long ADMIN_ID = 8L;
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long TASK_ID = 44L;
    private static final Long ASSIGNMENT_ID = 901L;
    private static final Instant NOW = Instant.parse("2026-12-04T20:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private TaskAssignmentRepository taskAssignmentRepository;
    @Mock
    private TaskExtensionRequestRepository taskExtensionRequestRepository;
    @Mock
    private TaskCommentRepository taskCommentRepository;
    @Mock
    private TaskTimerRepository taskTimerRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private com.likers.ams.notification.NotificationService notificationService;

    private EmployeeAccount admin;
    private EmployeeAccount employee;
    private TaskManagementService service;
    private CompanyPeriodResolver companyPeriodResolver;

    @BeforeEach
    void setUp() {
        admin = account(ADMIN_ID, EmployeeRole.ADMIN);
        employee = account(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        companyPeriodResolver = new CompanyPeriodResolver(CLOCK, "Asia/Kolkata");
        service = new TaskManagementService(
                taskRepository,
                taskAssignmentRepository,
                taskExtensionRequestRepository,
                taskCommentRepository,
                taskTimerRepository,
                employeeAccountRepository,
                auditLogService,
                notificationService,
                CLOCK,
                "Asia/Kolkata",
                companyPeriodResolver
        );
    }

    @Test
    void createStoresTaskDefinitionAndAuditsTheChange() {
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> {
            Task task = invocation.<Task>getArgument(0);
            task.setId(TASK_ID);
            return task;
        });

        AdminTaskResponse response = service.create(taskRequest(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(TASK_ID);
        assertThat(response.title()).isEqualTo("Prepare release notes");
        assertThat(response.priority()).isEqualTo(TaskPriority.HIGH);
        assertThat(response.dueOn()).isEqualTo(LocalDate.of(2026, 12, 12));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("TASK_CREATED"),
                eq("TASK"),
                eq(TASK_ID.toString()),
                eq(null),
                anyMap()
        );
    }

    @Test
    void updateChangesTaskDetailsAndAuditsBeforeAndAfterValues() {
        Task task = task(TASK_ID, "Old title");
        when(taskRepository.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        when(taskAssignmentRepository.findByTask_Id(TASK_ID)).thenReturn(List.of());
        when(taskRepository.save(task)).thenReturn(task);

        AdminTaskResponse response = service.update(TASK_ID, taskRequest(), ADMIN_ID);

        assertThat(response.title()).isEqualTo("Prepare release notes");
        assertThat(response.priority()).isEqualTo(TaskPriority.HIGH);
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("TASK_UPDATED"),
                eq("TASK"),
                eq(TASK_ID.toString()),
                anyMap(),
                anyMap()
        );
    }

    @Test
    void completedTaskCannotBeEdited() {
        Task task = task(TASK_ID, "Old title");
        TaskAssignment completed = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        completed.setStatus(TaskAssignmentStatus.DONE);
        completed.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        when(taskRepository.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        when(taskAssignmentRepository.findByTask_Id(TASK_ID)).thenReturn(List.of(completed));

        assertThatThrownBy(() -> service.update(TASK_ID, taskRequest(), ADMIN_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("completed or archived");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void adminTaskListIncludesTheAssignedEmployeeNameAndCode() {
        Task task = task(TASK_ID, "Prepare release notes");
        employee.setEmployeeCode("EMP-42");
        employee.setFirstName("Ada");
        employee.setLastName("Lovelace");
        TaskAssignment assigned = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        when(taskRepository.findAllByArchived(false)).thenReturn(List.of(task));
        when(taskAssignmentRepository.findByTask_IdIn(List.of(TASK_ID))).thenReturn(List.of(assigned));

        var page = service.listTasks(
                AttendanceReportPeriod.DAILY, LocalDate.of(2026, 12, 5), PageRequest.of(0, 20));

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().getFirst().assignedEmployeeName()).isEqualTo("Ada Lovelace");
        assertThat(page.content().getFirst().assignedEmployeeCode()).isEqualTo("EMP-42");
    }

    @Test
    void completedListingIncludesTheExtensionRequestHistory() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 1, 10, 0));
        assignment.setCompletedBy(admin);
        TaskExtensionRequest request = new TaskExtensionRequest();
        request.setId(55L);
        request.setStatus(TaskExtensionStatus.APPROVED);
        request.setReason("Blocked");
        request.setRequestedAtUtc(LocalDateTime.of(2026, 12, 1, 8, 0));
        request.setReviewedAtUtc(LocalDateTime.of(2026, 12, 1, 9, 0));
        when(taskAssignmentRepository.findCompletedInPeriod(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(assignment)));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of());
        when(taskExtensionRequestRepository.findByTaskAssignment_IdOrderByRequestedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of(request));

        var row = service.completedTasks(
                        AttendanceReportPeriod.DAILY,
                        LocalDate.of(2026, 12, 1),
                        PageRequest.of(0, 20))
                .content().getFirst();

        assertThat(row.completedByName()).isEqualTo("Test Admin");
        assertThat(row.extensionRequests()).hasSize(1);
        assertThat(row.extensionRequests().getFirst().status()).isEqualTo(TaskExtensionStatus.APPROVED);
        assertThat(row.extensionRequests().getFirst().reason()).isEqualTo("Blocked");
        assertThat(row.extensionRequests().getFirst().requestedAtUtc())
                .isEqualTo(LocalDateTime.of(2026, 12, 1, 8, 0));
        assertThat(row.extensionRequests().getFirst().reviewedAtUtc())
                .isEqualTo(LocalDateTime.of(2026, 12, 1, 9, 0));
    }

    @Test
    void reassigningATaskReturnsConflict() {
        Task task = task(TASK_ID, "Prepare release notes");
        when(taskRepository.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(taskAssignmentRepository.findByTask_Id(TASK_ID))
                .thenReturn(List.of(assignment(ASSIGNMENT_ID, EMPLOYEE_ID)));

        assertThatThrownBy(() -> service.assign(
                TASK_ID,
                new TaskAssignmentRequest(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)),
                ADMIN_ID
        ))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("cannot be assigned again");

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void archivedTaskCannotBeReassigned() {
        Task task = task(TASK_ID, "Prepare release notes");
        task.setArchived(true);
        when(taskRepository.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.assign(
                TASK_ID,
                new TaskAssignmentRequest(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)),
                ADMIN_ID
        ))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("archived task");
    }

    @Test
    void assignmentSnapshotsTheTaskTitleForHistoricalReports() {
        Task task = task(TASK_ID, "Prepare release notes");
        when(taskRepository.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);
        when(taskAssignmentRepository.save(any(TaskAssignment.class))).thenAnswer(invocation -> {
            TaskAssignment assignment = invocation.<TaskAssignment>getArgument(0);
            assignment.setId(ASSIGNMENT_ID);
            return assignment;
        });

        TaskAssignmentResponse response = service.assign(
                TASK_ID,
                new TaskAssignmentRequest(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)),
                ADMIN_ID
        );

        assertThat(response.id()).isEqualTo(ASSIGNMENT_ID);
        assertThat(response.taskTitleSnapshot()).isEqualTo("Prepare release notes");
        assertThat(response.scheduledFor()).isEqualTo(LocalDate.of(2026, 12, 5));
        InOrder lockOrder = inOrder(employeeAccountRepository, taskRepository);
        lockOrder.verify(employeeAccountRepository).findByIdForUpdate(EMPLOYEE_ID);
        lockOrder.verify(taskRepository).findByIdForUpdate(TASK_ID);
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("TASK_ASSIGNED"),
                eq("TASK_ASSIGNMENT"),
                eq(ASSIGNMENT_ID.toString()),
                eq(null),
                anyMap()
        );
    }

    @Test
    void taskAssignmentMustBeWithinTheTaskDateRange() {
        Task task = task(TASK_ID, "Prepare release notes");
        task.setStartsOn(LocalDate.of(2026, 12, 6));
        when(taskRepository.findByIdForUpdate(TASK_ID)).thenReturn(Optional.of(task));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.assign(
                TASK_ID,
                new TaskAssignmentRequest(EMPLOYEE_ID, LocalDate.of(2026, 12, 5)),
                ADMIN_ID
        ))
                .isInstanceOf(TaskValidationException.class)
                .hasMessageContaining("task date range");

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void taskDescriptionCannotExceedTheMysqlTextByteCapacity() {
        TaskDefinitionRequest request = new TaskDefinitionRequest(
                "Prepare release notes",
                "\uD83D\uDE00".repeat(16_384),
                null,
                TaskPriority.MEDIUM,
                TaskRecurrence.NONE,
                null,
                null
        );

        assertThatThrownBy(() -> service.create(request, ADMIN_ID))
                .isInstanceOf(TaskValidationException.class)
                .hasMessageContaining("description is too long");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void employeeCannotChangeAnotherEmployeesAssignment() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID + 1);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.changeStatus(
                ASSIGNMENT_ID,
                TaskAssignmentStatus.DONE,
                EMPLOYEE_ID,
                EmployeeRole.EMPLOYEE
        ))
                .isInstanceOf(TaskNotFoundException.class);

        verify(taskAssignmentRepository, never()).save(any());
        verify(auditLogService, never()).record(anyLong(), anyString(), anyString(), anyString(), anyMap(), anyMap());
    }

    @Test
    void employeeStatusChangeIsAudited() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(taskAssignmentRepository.save(assignment)).thenReturn(assignment);

        TaskAssignmentResponse response = service.changeStatus(
                ASSIGNMENT_ID,
                TaskAssignmentStatus.IN_PROGRESS,
                EMPLOYEE_ID,
                EmployeeRole.EMPLOYEE
        );

        assertThat(response.status()).isEqualTo(TaskAssignmentStatus.IN_PROGRESS);
        InOrder lockOrder = inOrder(employeeAccountRepository, taskAssignmentRepository);
        lockOrder.verify(employeeAccountRepository).findByIdForUpdate(EMPLOYEE_ID);
        lockOrder.verify(taskAssignmentRepository).findByIdForUpdate(ASSIGNMENT_ID);
        verify(auditLogService).record(
                eq(EMPLOYEE_ID),
                eq("TASK_ASSIGNMENT_STATUS_CHANGED"),
                eq("TASK_ASSIGNMENT"),
                eq(ASSIGNMENT_ID.toString()),
                anyMap(),
                anyMap()
        );
    }

    @Test
    void employeeCommentIsTrimmedAndAudited() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(taskCommentRepository.save(any(TaskComment.class))).thenAnswer(invocation -> {
            TaskComment comment = invocation.getArgument(0);
            comment.setId(1001L);
            return comment;
        });

        TaskCommentResponse response = service.addComment(
                ASSIGNMENT_ID,
                "  Build is ready for review.  ",
                EMPLOYEE_ID,
                EmployeeRole.EMPLOYEE
        );

        assertThat(response.id()).isEqualTo(1001L);
        assertThat(response.commentText()).isEqualTo("Build is ready for review.");
        verify(auditLogService).record(
                eq(EMPLOYEE_ID),
                eq("TASK_COMMENT_ADDED"),
                eq("TASK_ASSIGNMENT"),
                eq(ASSIGNMENT_ID.toString()),
                eq(null),
                anyMap()
        );
    }

    @Test
    void employeeTimerHistoryIsScopedToTheAssignmentOwnerAndUsesStoredIntervalDuration() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        AttendanceSession session = new AttendanceSession();
        session.setId(701L);
        TaskTimer timer = new TaskTimer();
        timer.setId(501L);
        timer.setTaskAssignment(assignment);
        timer.setEmployee(employee);
        timer.setAttendanceSession(session);
        timer.setStartedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 30));
        timer.setEndedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 45));
        timer.setEndReason(TaskTimerEndReason.BREAK);
        when(taskAssignmentRepository.findById(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(taskTimerRepository.findByTaskAssignment_IdAndEmployee_IdOrderByStartedAtUtcDesc(
                eq(ASSIGNMENT_ID),
                eq(EMPLOYEE_ID),
                any()
        )).thenReturn(new PageImpl<>(List.of(timer)));

        var response = service.timers(
                ASSIGNMENT_ID,
                EMPLOYEE_ID,
                EmployeeRole.EMPLOYEE,
                PageRequest.of(0, 20)
        );

        TaskTimerResponse timerResponse = response.content().getFirst();
        assertThat(timerResponse.id()).isEqualTo(501L);
        assertThat(timerResponse.attendanceSessionId()).isEqualTo(701L);
        assertThat(timerResponse.endReason()).isEqualTo(TaskTimerEndReason.BREAK);
        assertThat(timerResponse.durationSeconds()).isEqualTo(900);
        verify(taskTimerRepository).findByTaskAssignment_IdAndEmployee_IdOrderByStartedAtUtcDesc(
                ASSIGNMENT_ID,
                EMPLOYEE_ID,
                PageRequest.of(0, 20)
        );
    }

    @Test
    void employeeMarkingDoneStopsRunningTimerAndWaitsForAdminCheck() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        TaskTimer runningTimer = new TaskTimer();
        runningTimer.setId(501L);
        runningTimer.setTaskAssignment(assignment);
        runningTimer.setEmployee(employee);
        runningTimer.setStartedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 30));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of(runningTimer));
        when(taskTimerRepository.saveAndFlush(runningTimer)).thenReturn(runningTimer);
        when(taskAssignmentRepository.save(assignment)).thenReturn(assignment);
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.ADMIN), any()))
                .thenReturn(new PageImpl<>(List.of(admin)));

        TaskAssignmentResponse response = service.changeStatus(
                ASSIGNMENT_ID,
                TaskAssignmentStatus.DONE,
                EMPLOYEE_ID,
                EmployeeRole.EMPLOYEE
        );

        assertThat(response.status()).isEqualTo(TaskAssignmentStatus.DONE);
        assertThat(response.completedAtUtc()).isNull();
        assertThat(response.completedBy()).isNull();
        assertThat(runningTimer.getEndedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(runningTimer.getEndReason()).isEqualTo(TaskTimerEndReason.MANUAL);
        verify(auditLogService).record(
                eq(EMPLOYEE_ID), eq("TASK_TIMER_STOPPED"), eq("TASK_TIMER"), eq("501"),
                anyMap(), anyMap());
        verify(notificationService).notifyEmployee(
                eq(ADMIN_ID), eq("TASK"), eq("Task completed"), any(), eq("TASK_COMPLETED:901"));
    }

    @Test
    void employeeCanMarkInProgressDone() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.IN_PROGRESS);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(taskAssignmentRepository.save(assignment)).thenReturn(assignment);
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.ADMIN), any()))
                .thenReturn(new PageImpl<>(List.of()));

        TaskAssignmentResponse response = service.changeStatus(
                ASSIGNMENT_ID, TaskAssignmentStatus.DONE, EMPLOYEE_ID, EmployeeRole.EMPLOYEE);

        assertThat(response.status()).isEqualTo(TaskAssignmentStatus.DONE);
        assertThat(assignment.getCompletedAtUtc()).isNull();
    }

    @Test
    void employeeCannotMarkBlockedAssignmentDone() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.BLOCKED);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.changeStatus(
                ASSIGNMENT_ID, TaskAssignmentStatus.DONE, EMPLOYEE_ID, EmployeeRole.EMPLOYEE))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("TODO or IN_PROGRESS");

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void employeeCannotMoveAWaitingAssignmentBackToTodo() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.changeStatus(
                ASSIGNMENT_ID, TaskAssignmentStatus.TODO, EMPLOYEE_ID, EmployeeRole.EMPLOYEE))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("waiting for the admin check");

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void employeeCannotEditACompletedAssignment() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.changeStatus(
                ASSIGNMENT_ID, TaskAssignmentStatus.IN_PROGRESS, EMPLOYEE_ID, EmployeeRole.EMPLOYEE))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("already completed");

        verify(taskAssignmentRepository, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = TaskAssignmentStatus.class, names = {"TODO", "IN_PROGRESS"})
    void adminCompletesAnOpenAssignmentWithServerTimeAndIdentity(TaskAssignmentStatus openStatus) {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(openStatus);
        TaskTimer timer = new TaskTimer();
        timer.setId(501L);
        timer.setTaskAssignment(assignment);
        timer.setEmployee(employee);
        timer.setStartedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 30));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of(timer));
        when(taskTimerRepository.saveAndFlush(timer)).thenReturn(timer);
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);
        when(taskAssignmentRepository.save(assignment)).thenReturn(assignment);

        TaskAssignmentResponse response = service.completeAssignment(ASSIGNMENT_ID, ADMIN_ID);

        assertThat(response.status()).isEqualTo(TaskAssignmentStatus.DONE);
        assertThat(response.completedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(response.completedBy()).isEqualTo(ADMIN_ID);
        assertThat(timer.getEndedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(timer.getEndReason()).isEqualTo(TaskTimerEndReason.MANUAL);
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("TASK_TIMER_STOPPED"), eq("TASK_TIMER"), eq("501"),
                anyMap(), anyMap());
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("TASK_ASSIGNMENT_COMPLETED"), eq("TASK_ASSIGNMENT"), eq("901"),
                anyMap(), anyMap());
    }

    @Test
    void adminCompletesAWaitingAssignmentWithServerTimeAndIdentity() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of());
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);
        when(taskAssignmentRepository.save(assignment)).thenReturn(assignment);

        TaskAssignmentResponse response = service.completeAssignment(ASSIGNMENT_ID, ADMIN_ID);

        assertThat(response.status()).isEqualTo(TaskAssignmentStatus.DONE);
        assertThat(response.completedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(response.completedBy()).isEqualTo(ADMIN_ID);
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("TASK_ASSIGNMENT_COMPLETED"), eq("TASK_ASSIGNMENT"), eq("901"),
                anyMap(), anyMap());
    }

    @Test
    void adminCannotCompleteACancelledAssignment() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.CANCELLED);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.completeAssignment(ASSIGNMENT_ID, ADMIN_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("open task assignment");

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void adminCannotCompleteAnAlreadyCompletedAssignment() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.completeAssignment(ASSIGNMENT_ID, ADMIN_ID))
                .isInstanceOf(TaskConflictException.class);

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void adminSendBackReturnsToTodoWithNoteAndKeepsTimerHistory() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        TaskTimer endedTimer = new TaskTimer();
        endedTimer.setId(501L);
        endedTimer.setTaskAssignment(assignment);
        endedTimer.setEmployee(employee);
        endedTimer.setStartedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        endedTimer.setEndedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 30));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(taskAssignmentRepository.save(assignment)).thenReturn(assignment);
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of(endedTimer));

        TaskAssignmentResponse response = service.sendBackAssignment(ASSIGNMENT_ID, "  Please redo  ", ADMIN_ID);

        assertThat(response.status()).isEqualTo(TaskAssignmentStatus.TODO);
        assertThat(response.completedAtUtc()).isNull();
        assertThat(response.completedBy()).isNull();
        assertThat(response.adminNote()).isEqualTo("Please redo");
        assertThat(response.totalWorkedSeconds()).isEqualTo(1800);
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("TASK_ASSIGNMENT_SENT_BACK"), eq("TASK_ASSIGNMENT"), eq("901"),
                anyMap(), anyMap());
    }

    @Test
    void adminCannotSendBackAnAssignmentThatIsNotWaiting() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.IN_PROGRESS);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.sendBackAssignment(ASSIGNMENT_ID, "Redo", ADMIN_ID))
                .isInstanceOf(TaskConflictException.class);

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void completedTaskIsImmutableThroughAdminCompleteAndSendBack() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.completeAssignment(ASSIGNMENT_ID, ADMIN_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("already completed");
        assertThatThrownBy(() -> service.sendBackAssignment(ASSIGNMENT_ID, "Redo", ADMIN_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("waiting for the admin check");

        verify(taskAssignmentRepository, never()).save(any());
    }

    @Test
    void completedListingReadsBackfilledRowWithNullCompletedBy() {
        TaskAssignment assignment = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 1, 10, 0));
        assignment.setCompletedBy(null);
        when(taskAssignmentRepository.findCompletedInPeriod(
                eq(LocalDateTime.of(2026, 11, 30, 18, 30)),
                eq(LocalDateTime.of(2026, 12, 1, 18, 30)),
                any()))
                .thenReturn(new PageImpl<>(List.of(assignment)));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of());
        when(taskExtensionRequestRepository.findByTaskAssignment_IdOrderByRequestedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of());

        var response = service.completedTasks(
                        AttendanceReportPeriod.DAILY,
                        LocalDate.of(2026, 12, 1),
                        PageRequest.of(0, 20))
                .content().getFirst();

        assertThat(response.completedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 1, 10, 0));
        assertThat(response.completedBy()).isNull();
        assertThat(response.completedByName()).isNull();
        assertThat(response.extensionRequests()).isEmpty();
    }

    @Test
    void assignmentTabsDefaultToInProgressForTheDailyPeriod() {
        when(taskAssignmentRepository.findInProgressTab(
                eq(null), eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 12, 5)), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.myAssignments(EMPLOYEE_ID, null, null, null, PageRequest.of(0, 20));

        verify(taskAssignmentRepository).findInProgressTab(
                null,
                EMPLOYEE_ID,
                LocalDate.of(2026, 12, 5),
                PageRequest.of(0, 20, Sort.by(Sort.Order.asc("id")))
        );
    }

    @Test
    void completedListingUsesTheMondayBasedWeekUtcBounds() {
        when(taskAssignmentRepository.findCompletedInPeriod(
                eq(LocalDateTime.of(2026, 12, 6, 18, 30)),
                eq(LocalDateTime.of(2026, 12, 13, 18, 30)),
                any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.completedTasks(
                AttendanceReportPeriod.WEEKLY,
                LocalDate.of(2026, 12, 9),
                PageRequest.of(0, 20)
        );

        verify(taskAssignmentRepository).findCompletedInPeriod(
                LocalDateTime.of(2026, 12, 6, 18, 30),
                LocalDateTime.of(2026, 12, 13, 18, 30),
                PageRequest.of(0, 20, Sort.by(Sort.Order.asc("id")))
        );
    }

    @Test
    void completedListingUsesTheWholeLeapYearAndLeapFebruary() {
        when(taskAssignmentRepository.findCompletedInPeriod(
                eq(LocalDateTime.of(2027, 12, 31, 18, 30)),
                eq(LocalDateTime.of(2028, 12, 31, 18, 30)),
                any()))
                .thenReturn(new PageImpl<>(List.of()));
        when(taskAssignmentRepository.findCompletedInPeriod(
                eq(LocalDateTime.of(2028, 1, 31, 18, 30)),
                eq(LocalDateTime.of(2028, 2, 29, 18, 30)),
                any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.completedTasks(
                AttendanceReportPeriod.YEARLY,
                LocalDate.of(2028, 2, 10),
                PageRequest.of(0, 20)
        );
        service.completedTasks(
                AttendanceReportPeriod.MONTHLY,
                LocalDate.of(2028, 2, 10),
                PageRequest.of(0, 20)
        );

        verify(taskAssignmentRepository).findCompletedInPeriod(
                LocalDateTime.of(2027, 12, 31, 18, 30),
                LocalDateTime.of(2028, 12, 31, 18, 30),
                PageRequest.of(0, 20, Sort.by(Sort.Order.asc("id")))
        );
        verify(taskAssignmentRepository).findCompletedInPeriod(
                LocalDateTime.of(2028, 1, 31, 18, 30),
                LocalDateTime.of(2028, 2, 29, 18, 30),
                PageRequest.of(0, 20, Sort.by(Sort.Order.asc("id")))
        );
    }

    @Test
    void inProgressAndPendingTabsCarryOpenWorkThroughThePeriodEnd() {
        when(taskAssignmentRepository.findInProgressTab(
                eq(null), eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 12, 13)), any()))
                .thenReturn(new PageImpl<>(List.of()));
        when(taskAssignmentRepository.findPendingTab(
                eq(null), eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 12, 13)), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.myAssignments(EMPLOYEE_ID, TaskAssignmentTab.IN_PROGRESS,
                AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 9), PageRequest.of(0, 20));
        service.myAssignments(EMPLOYEE_ID, TaskAssignmentTab.PENDING,
                AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 9), PageRequest.of(0, 20));

        verify(taskAssignmentRepository).findInProgressTab(
                null, EMPLOYEE_ID, LocalDate.of(2026, 12, 13), PageRequest.of(0, 20, Sort.by("id")));
        verify(taskAssignmentRepository).findPendingTab(
                null, EMPLOYEE_ID, LocalDate.of(2026, 12, 13), PageRequest.of(0, 20, Sort.by("id")));
    }

    @Test
    void extensionAndDueTabUsesTheRequestWindowAndCompanyToday() {
        when(taskAssignmentRepository.findExtensionAndDueTab(
                eq(null), eq(EMPLOYEE_ID),
                eq(LocalDateTime.of(2026, 12, 4, 18, 30)),
                eq(LocalDateTime.of(2026, 12, 5, 18, 30)),
                eq(LocalDate.of(2026, 12, 5)),
                any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.myAssignments(
                EMPLOYEE_ID,
                TaskAssignmentTab.EXTENSION_AND_DUE,
                AttendanceReportPeriod.DAILY,
                LocalDate.of(2026, 12, 5),
                PageRequest.of(0, 20)
        );

        verify(taskAssignmentRepository).findExtensionAndDueTab(
                null,
                EMPLOYEE_ID,
                LocalDateTime.of(2026, 12, 4, 18, 30),
                LocalDateTime.of(2026, 12, 5, 18, 30),
                LocalDate.of(2026, 12, 5),
                PageRequest.of(0, 20, Sort.by("id"))
        );
    }

    @Test
    void tabCountsAreReturnedForAllThreeTabs() {
        when(taskAssignmentRepository.findInProgressTab(any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        when(taskAssignmentRepository.countInProgressTab(null, EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(1L);
        when(taskAssignmentRepository.countExtensionAndDueTab(
                null, EMPLOYEE_ID,
                LocalDateTime.of(2026, 12, 4, 18, 30),
                LocalDateTime.of(2026, 12, 5, 18, 30),
                LocalDate.of(2026, 12, 5)))
                .thenReturn(3L);
        when(taskAssignmentRepository.countPendingTab(null, EMPLOYEE_ID, LocalDate.of(2026, 12, 5)))
                .thenReturn(4L);

        var response = service.myAssignments(
                EMPLOYEE_ID,
                TaskAssignmentTab.IN_PROGRESS,
                AttendanceReportPeriod.DAILY,
                LocalDate.of(2026, 12, 5),
                PageRequest.of(0, 20)
        );

        assertThat(response.tabCounts()).isEqualTo(new com.likers.ams.task.api.TaskAssignmentTabCounts(
                1, 3, 4));
    }

    @Test
    void adminListingIsScopedToTheTaskAndEmployeeListingToThePrincipal() {
        when(taskRepository.existsById(TASK_ID)).thenReturn(true);
        when(taskAssignmentRepository.findInProgressTab(eq(TASK_ID), eq(null), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        when(taskAssignmentRepository.findInProgressTab(eq(null), eq(EMPLOYEE_ID), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        service.listAssignments(TASK_ID, TaskAssignmentTab.IN_PROGRESS,
                AttendanceReportPeriod.DAILY, null, PageRequest.of(0, 20));
        service.myAssignments(EMPLOYEE_ID, TaskAssignmentTab.IN_PROGRESS,
                AttendanceReportPeriod.DAILY, null, PageRequest.of(0, 20));

        verify(taskAssignmentRepository).findInProgressTab(eq(TASK_ID), eq(null), any(), any());
        verify(taskAssignmentRepository).findInProgressTab(eq(null), eq(EMPLOYEE_ID), any(), any());
    }

    @Test
    void assignmentPagesAlwaysEndWithAStableIdSort() {
        when(taskAssignmentRepository.findInProgressTab(any(), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));
        org.mockito.ArgumentCaptor<Pageable> pageableCaptor =
                org.mockito.ArgumentCaptor.forClass(Pageable.class);

        service.myAssignments(
                EMPLOYEE_ID,
                TaskAssignmentTab.IN_PROGRESS,
                AttendanceReportPeriod.DAILY,
                null,
                PageRequest.of(0, 20, Sort.by("scheduledFor"))
        );

        verify(taskAssignmentRepository).findInProgressTab(
                eq(null), eq(EMPLOYEE_ID), any(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getSort().toList())
                .extracting(Sort.Order::getProperty)
                .containsExactly("scheduledFor", "id");
    }

    @Test
    void waitingAssignmentsAreFlaggedForTheAdmin() {
        TaskAssignment waiting = assignment(ASSIGNMENT_ID, EMPLOYEE_ID);
        waiting.setStatus(TaskAssignmentStatus.DONE);
        TaskAssignment inProgress = assignment(ASSIGNMENT_ID + 1, EMPLOYEE_ID);
        inProgress.setStatus(TaskAssignmentStatus.IN_PROGRESS);
        when(taskAssignmentRepository.findInProgressTab(eq(null), eq(EMPLOYEE_ID), any(), any()))
                .thenReturn(new PageImpl<>(List.of(waiting, inProgress)));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(any()))
                .thenReturn(List.of());

        var page = service.myAssignments(
                EMPLOYEE_ID,
                TaskAssignmentTab.IN_PROGRESS,
                AttendanceReportPeriod.DAILY,
                LocalDate.of(2026, 12, 5),
                PageRequest.of(0, 20)
        );

        assertThat(page.content())
                .extracting(TaskAssignmentResponse::waitingForAdmin)
                .containsExactly(true, false);
    }

    private TaskDefinitionRequest taskRequest() {
        return new TaskDefinitionRequest(
                "Prepare release notes",
                "Collect release changes",
                "Release 2.0",
                TaskPriority.HIGH,
                TaskRecurrence.NONE,
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 12)
        );
    }

    private Task task(Long id, String title) {
        Task task = new Task();
        task.setId(id);
        task.setTitle(title);
        task.setDescription("Collect release changes");
        task.setProjectName("Release 2.0");
        task.setPriority(TaskPriority.HIGH);
        task.setRecurrence(TaskRecurrence.NONE);
        task.setStartsOn(LocalDate.of(2026, 12, 1));
        task.setDueOn(LocalDate.of(2026, 12, 12));
        task.setCreatedBy(admin);
        task.setCreatedAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        task.setUpdatedAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        return task;
    }

    private TaskAssignment assignment(Long id, Long employeeId) {
        EmployeeAccount owner = employeeId.equals(EMPLOYEE_ID) ? employee : account(employeeId, EmployeeRole.EMPLOYEE);
        TaskAssignment assignment = new TaskAssignment();
        assignment.setId(id);
        assignment.setTask(task(TASK_ID, "Prepare release notes"));
        assignment.setEmployee(owner);
        assignment.setTaskTitleSnapshot("Prepare release notes");
        assignment.setScheduledFor(LocalDate.of(2026, 12, 5));
        assignment.setStatus(TaskAssignmentStatus.TODO);
        assignment.setAssignedBy(admin);
        assignment.setAssignedAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        assignment.setUpdatedAtUtc(LocalDateTime.of(2026, 12, 4, 20, 0));
        return assignment;
    }

    private EmployeeAccount account(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        account.setFirstName("Test");
        account.setLastName(role == EmployeeRole.ADMIN ? "Admin" : "Employee");
        return account;
    }
}
