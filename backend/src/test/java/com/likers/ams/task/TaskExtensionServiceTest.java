package com.likers.ams.task;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.task.api.TaskExtensionDecisionRequest;
import com.likers.ams.task.api.TaskExtensionSubmission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskExtensionServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ADMIN_ID = 7L;
    private static final Long ASSIGNMENT_ID = 901L;
    private static final Long REQUEST_ID = 55L;

    @Mock private TaskExtensionRequestRepository requestRepository;
    @Mock private TaskAssignmentRepository taskAssignmentRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private NotificationService notificationService;

    private TaskExtensionService service;
    private EmployeeAccount employee;
    private EmployeeAccount admin;
    private TaskAssignment assignment;

    @BeforeEach
    void setUp() {
        service = new TaskExtensionService(
                requestRepository,
                taskAssignmentRepository,
                employeeAccountRepository,
                auditLogService,
                notificationService,
                Clock.fixed(NOW, ZoneOffset.UTC),
                "Asia/Kolkata"
        );
        employee = account(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        admin = account(ADMIN_ID, EmployeeRole.ADMIN);
        assignment = new TaskAssignment();
        assignment.setId(ASSIGNMENT_ID);
        assignment.setEmployee(employee);
        assignment.setStatus(TaskAssignmentStatus.IN_PROGRESS);
        Task task = new Task();
        task.setId(12L);
        task.setTitle("Prepare release notes");
        task.setDueOn(LocalDate.of(2026, 12, 1));
        task.setTitle("Prepare release notes");
        assignment.setTask(task);
        assignment.setTaskTitleSnapshot("Prepare release notes");
        lenient().when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        lenient().when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
    }

    @Test
    void adminListFiltersByTheRequestedPeriodInUtc() {
        var page = org.springframework.data.domain.PageRequest.of(0, 20);
        when(requestRepository.findAdminInRange(
                java.time.LocalDateTime.of(2026, 12, 4, 18, 30),
                java.time.LocalDateTime.of(2026, 12, 5, 18, 30),
                page))
                .thenReturn(new PageImpl<>(List.of(pendingRequest())));

        var response = service.adminList(
                java.time.LocalDateTime.of(2026, 12, 4, 18, 30),
                java.time.LocalDateTime.of(2026, 12, 5, 18, 30),
                page
        );

        assertThat(response.getContent()).hasSize(1);
        assertThat(response.getContent().getFirst().employeeName()).isEqualTo("Test Employee");
        assertThat(response.getContent().getFirst().employeeCode()).isEqualTo("EMP-42");
        assertThat(response.getContent().getFirst().department()).isEqualTo("Engineering");
        assertThat(response.getContent().getFirst().taskTitleSnapshot())
                .isEqualTo("Prepare release notes");
        verify(requestRepository, never()).findAllByOrderByRequestedAtUtcDesc(any());
    }

    @Test
    void requestCreatesPendingExtensionAndNotifiesAdmins() {
        when(requestRepository.existsByTaskAssignment_IdAndStatus(ASSIGNMENT_ID, TaskExtensionStatus.PENDING))
                .thenReturn(false);
        when(requestRepository.saveAndFlush(any(TaskExtensionRequest.class))).thenAnswer(invocation -> {
            TaskExtensionRequest request = invocation.getArgument(0);
            request.setId(REQUEST_ID);
            return request;
        });
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.ADMIN), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(admin)));

        var response = service.request(
                EMPLOYEE_ID, ASSIGNMENT_ID, new TaskExtensionSubmission(3, "Blocked on review"));

        assertThat(response.status()).isEqualTo(TaskExtensionStatus.PENDING);
        assertThat(response.requestedDays()).isEqualTo(3);
        verify(notificationService).notifyEmployee(
                eq(ADMIN_ID), eq("TASK"), any(), any(), eq("TASK_EXTENSION_REQUESTED:55"));
    }

    @Test
    void requestBeforeTheDueDateIsRejected() {
        assignment.getTask().setDueOn(LocalDate.of(2026, 12, 10));

        assertThatThrownBy(() -> service.request(
                EMPLOYEE_ID, ASSIGNMENT_ID, new TaskExtensionSubmission(3, "Too early")))
                .isInstanceOf(TaskConflictException.class);
    }

    @Test
    void onlyOnePendingRequestPerAssignment() {
        when(requestRepository.existsByTaskAssignment_IdAndStatus(ASSIGNMENT_ID, TaskExtensionStatus.PENDING))
                .thenReturn(true);

        assertThatThrownBy(() -> service.request(
                EMPLOYEE_ID, ASSIGNMENT_ID, new TaskExtensionSubmission(3, "Again")))
                .isInstanceOf(TaskConflictException.class);
    }

    @Test
    void requestIsRejectedWhileWaitingForAdminCheck() {
        assignment.setStatus(TaskAssignmentStatus.DONE);

        assertThatThrownBy(() -> service.request(
                EMPLOYEE_ID, ASSIGNMENT_ID, new TaskExtensionSubmission(3, "Waiting")))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("waiting for the admin check");

        verify(requestRepository, never()).saveAndFlush(any());
    }

    @Test
    void requestIsRejectedWhenAssignmentIsCompleted() {
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 10, 0));

        assertThatThrownBy(() -> service.request(
                EMPLOYEE_ID, ASSIGNMENT_ID, new TaskExtensionSubmission(3, "Completed")))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("completed");

        verify(requestRepository, never()).saveAndFlush(any());
    }

    @Test
    void approvalIsRejectedWhenAssignmentIsCompleted() {
        TaskExtensionRequest request = pendingRequest();
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 10, 0));
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.decide(
                ADMIN_ID,
                REQUEST_ID,
                new TaskExtensionDecisionRequest(TaskExtensionStatus.APPROVED, 1, "Approved")))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("already closed");

        verify(taskAssignmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void anotherEmployeesAssignmentIsNotVisible() {
        EmployeeAccount other = account(99L, EmployeeRole.EMPLOYEE);
        when(employeeAccountRepository.findByIdForUpdate(99L)).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> service.request(
                99L, ASSIGNMENT_ID, new TaskExtensionSubmission(3, "Not mine")))
                .isInstanceOf(TaskNotFoundException.class);
    }

    @Test
    void approveMovesTheDueDateByTheApprovedCalendarDays() {
        TaskExtensionRequest request = pendingRequest();
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));
        when(taskAssignmentRepository.saveAndFlush(any(TaskAssignment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(requestRepository.saveAndFlush(any(TaskExtensionRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);

        var response = service.decide(
                ADMIN_ID,
                REQUEST_ID,
                new TaskExtensionDecisionRequest(TaskExtensionStatus.APPROVED, 5, "Approved five days")
        );

        assertThat(assignment.getEffectiveDueOn()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(response.approvedDays()).isEqualTo(5);
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("TASK"), any(), any(), eq("TASK_EXTENSION_APPROVED:55"));
    }

    @Test
    void rejectKeepsTheDueDateAndNotifiesTheEmployee() {
        TaskExtensionRequest request = pendingRequest();
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));
        when(requestRepository.saveAndFlush(any(TaskExtensionRequest.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);

        service.decide(
                ADMIN_ID,
                REQUEST_ID,
                new TaskExtensionDecisionRequest(TaskExtensionStatus.REJECTED, null, "Not enough evidence")
        );

        assertThat(assignment.getEffectiveDueOn()).isNull();
        verify(taskAssignmentRepository, never()).saveAndFlush(any());
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("TASK"), any(), any(), eq("TASK_EXTENSION_REJECTED:55"));
    }

    @Test
    void anAdminCannotApproveTheirOwnRequest() {
        TaskExtensionRequest request = pendingRequest();
        request.setEmployee(admin);
        when(requestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.decide(
                ADMIN_ID,
                REQUEST_ID,
                new TaskExtensionDecisionRequest(TaskExtensionStatus.APPROVED, 1, "Mine")))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("own");
    }

    private TaskExtensionRequest pendingRequest() {
        TaskExtensionRequest request = new TaskExtensionRequest();
        request.setId(REQUEST_ID);
        request.setTaskAssignment(assignment);
        request.setEmployee(employee);
        request.setRequestedDays(3);
        request.setReason("Blocked");
        request.setStatus(TaskExtensionStatus.PENDING);
        request.setRequestedAtUtc(LocalDateTime.of(2026, 12, 4, 10, 0));
        request.setUpdatedAtUtc(LocalDateTime.of(2026, 12, 4, 10, 0));
        return request;
    }

    private EmployeeAccount account(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        account.setFirstName("Test");
        account.setLastName(role == EmployeeRole.ADMIN ? "Admin" : "Employee");
        account.setEmployeeCode("EMP-" + id);
        account.setDepartment("Engineering");
        return account;
    }
}
