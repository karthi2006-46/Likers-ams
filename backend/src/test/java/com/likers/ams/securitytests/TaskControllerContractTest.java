package com.likers.ams.securitytests;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.security.SecurityConfiguration;
import com.likers.ams.task.TaskAssignmentTab;
import com.likers.ams.task.TaskManagementService;
import com.likers.ams.task.TaskAssignmentStatus;
import com.likers.ams.task.TaskExtensionService;
import com.likers.ams.task.TaskPriority;
import com.likers.ams.task.TaskRecurrence;
import com.likers.ams.task.TaskTimerService;
import com.likers.ams.task.api.AdminTaskResponse;
import com.likers.ams.task.api.CompletedTaskResponse;
import com.likers.ams.task.api.EmployeeTaskController;
import com.likers.ams.task.api.TaskAssignmentPageResponse;
import com.likers.ams.task.api.TaskAssignmentResponse;
import com.likers.ams.task.api.TaskAssignmentTabCounts;
import com.likers.ams.task.api.TaskCommentResponse;
import com.likers.ams.task.api.TaskController;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.task.api.TaskPageResponse;
import com.likers.ams.task.api.TaskResponse;
import com.likers.ams.task.api.TaskTimerController;
import com.likers.ams.task.api.TaskTimerResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = TaskControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class TaskControllerContractTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ADMIN_ID = 7L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TaskManagementService taskManagementService;
    @Autowired
    private TaskTimerService taskTimerService;

    @Test
    void adminCanCreateTaskWithCsrfProtection() throws Exception {
        when(taskManagementService.create(org.mockito.ArgumentMatchers.any(), eq(ADMIN_ID)))
                .thenReturn(adminTaskResponse());

        mockMvc.perform(post("/api/v1/tasks")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Prepare release notes",
                                  "priority":"MEDIUM",
                                  "recurrence":"NONE"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(12))
                .andExpect(jsonPath("$.title").value("Prepare release notes"));

        verify(taskManagementService).create(org.mockito.ArgumentMatchers.any(), eq(ADMIN_ID));
    }

    @Test
    void adminCanListAndEditTasksWithPeriodAndNoTaskFilter() throws Exception {
        AdminTaskResponse activeTask = adminTaskResponse();
        when(taskManagementService.listTasks(eq(AttendanceReportPeriod.WEEKLY), any(), any()))
                .thenReturn(new TaskPageResponse<>(java.util.List.of(activeTask), 0, 100, 1, 1));
        when(taskManagementService.update(eq(12L), any(), eq(ADMIN_ID))).thenReturn(activeTask);

        mockMvc.perform(get("/api/v1/tasks")
                        .session(authenticatedSession())
                        .param("period", "WEEKLY")
                        .param("size", "500")
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(12))
                .andExpect(jsonPath("$.content[0].assignedEmployeeName").value("Ada Lovelace"))
                .andExpect(jsonPath("$.content[0].assignedEmployeeCode").value("EMP-42"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                        "/api/v1/tasks/12")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title":"Prepare release notes",
                                  "priority":"MEDIUM",
                                  "recurrence":"NONE"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Prepare release notes"));
    }

    @Test
    void assigningTaskToUnknownEmployeeReturnsNotFound() throws Exception {
        when(taskManagementService.assign(eq(12L), org.mockito.ArgumentMatchers.any(), eq(ADMIN_ID)))
                .thenThrow(new EmployeeNotFoundException(999L));

        mockMvc.perform(post("/api/v1/tasks/12/assignments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "employeeId":999,
                                  "scheduledFor":"2026-12-05"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_NOT_FOUND"));
    }

    @Test
    void employeeCannotListOverdueAssignments() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/assignments/overdue")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanListOverdueAssignments() throws Exception {
        when(taskManagementService.overdueAssignments(any())).thenReturn(
                new TaskPageResponse<TaskAssignmentResponse>(
                        java.util.List.of(), 0, 20, 0, 0));
        mockMvc.perform(get("/api/v1/tasks/assignments/overdue")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void employeeCannotUseAdminTaskManagement() throws Exception {
        mockMvc.perform(get("/api/v1/tasks")
                        .session(authenticatedSession())
                        .param("period", "WEEKLY")
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotCreateTasks() throws Exception {
        mockMvc.perform(post("/api/v1/tasks")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Prepare report\",\"priority\":\"MEDIUM\",\"recurrence\":\"NONE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotUpdateTasks() throws Exception {
        mockMvc.perform(put("/api/v1/tasks/1")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Prepare report\",\"priority\":\"MEDIUM\",\"recurrence\":\"NONE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeGets403OnCompletedAndTabListings() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/tasks/tabs")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotListTaskAssignments() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/1/assignments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminTabAndCompletedListingsAcceptPeriodAndDateFilters() throws Exception {
        when(taskManagementService.listAssignments(
                eq(null),
                eq(TaskAssignmentTab.EXTENSION_AND_DUE),
                eq(AttendanceReportPeriod.WEEKLY),
                eq(java.time.LocalDate.of(2026, 12, 9)),
                any()))
                .thenReturn(new TaskAssignmentPageResponse(
                        java.util.List.of(),
                        0,
                        20,
                        0,
                        0,
                        new TaskAssignmentTabCounts(1, 3, 4)
                ));
        when(taskManagementService.completedTasks(
                eq(AttendanceReportPeriod.YEARLY),
                eq(java.time.LocalDate.of(2028, 2, 29)),
                any()))
                .thenReturn(new TaskPageResponse<>(java.util.List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/tasks/tabs")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .param("tab", "EXTENSION_AND_DUE")
                        .param("period", "WEEKLY")
                        .param("date", "2026-12-09"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tabCounts.pending").value(4));

        mockMvc.perform(get("/api/v1/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .param("period", "YEARLY")
                        .param("date", "2028-02-29"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void employeeAssignmentListingUsesThePrincipalAndNotAClientEmployeeId() throws Exception {
        when(taskManagementService.myAssignments(
                eq(EMPLOYEE_ID),
                eq(TaskAssignmentTab.IN_PROGRESS),
                eq(AttendanceReportPeriod.DAILY),
                org.mockito.ArgumentMatchers.isNull(),
                any()))
                .thenReturn(assignmentPage());

        mockMvc.perform(get("/api/v1/employee/tasks/assignments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .param("employeeId", "99"))
                .andExpect(status().isOk());

        verify(taskManagementService).myAssignments(
                eq(EMPLOYEE_ID),
                eq(TaskAssignmentTab.IN_PROGRESS),
                eq(AttendanceReportPeriod.DAILY),
                org.mockito.ArgumentMatchers.isNull(),
                any());
    }

    @Test
    void invalidAssignmentTabPeriodOrDateReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/tabs")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .param("tab", "NOPE"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/tasks/tabs")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .param("tab", "COMPLETED"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .param("date", "2026-13-40"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void employeeCannotAssignTasks() throws Exception {
        mockMvc.perform(post("/api/v1/tasks/1/assignments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":42,\"scheduledFor\":\"2026-12-05\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadAdminTaskComments() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/assignments/1/comments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadAdminTaskTimers() throws Exception {
        mockMvc.perform(get("/api/v1/tasks/assignments/1/timers")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotCompleteOrSendBackAssignments() throws Exception {
        mockMvc.perform(post("/api/v1/tasks/assignments/901/complete")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf()))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/tasks/assignments/901/send-back")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"adminNote\":\"Please redo\"}"))
                .andExpect(status().isForbidden());

        verify(taskManagementService, never()).completeAssignment(any(), any());
        verify(taskManagementService, never()).sendBackAssignment(any(), any(), any());
    }

    @Test
    void adminCanCompleteAndSendBackAssignments() throws Exception {
        when(taskManagementService.completeAssignment(901L, ADMIN_ID))
                .thenReturn(completedAssignmentResponse());
        when(taskManagementService.sendBackAssignment(901L, "Please redo", ADMIN_ID))
                .thenReturn(sentBackAssignmentResponse());

        mockMvc.perform(post("/api/v1/tasks/assignments/901/complete")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.completedAtUtc").value("2026-12-05T20:00:00"))
                .andExpect(jsonPath("$.completedBy").value(ADMIN_ID));

        mockMvc.perform(post("/api/v1/tasks/assignments/901/send-back")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"adminNote\":\"Please redo\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.adminNote").value("Please redo"))
                .andExpect(jsonPath("$.completedAtUtc").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void employeeCanStartTaskTimerWithCsrfProtection() throws Exception {
        when(taskTimerService.start(EMPLOYEE_ID, 901L)).thenReturn(new TaskTimerResponse(
                501L,
                901L,
                701L,
                LocalDateTime.parse("2026-12-05T19:00:00"),
                null,
                null,
                null,
                0
        ));

        mockMvc.perform(post("/api/v1/task-timers")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskAssignmentId\":901}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(501))
                .andExpect(jsonPath("$.endReason").doesNotExist());

        verify(taskTimerService).start(EMPLOYEE_ID, 901L);
    }

    @Test
    void adminCanReviewAssignmentTimerHistory() throws Exception {
        when(taskManagementService.timers(eq(901L), eq(ADMIN_ID), eq(EmployeeRole.ADMIN), any()))
                .thenReturn(new TaskPageResponse<>(java.util.List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/tasks/assignments/901/timers")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page").value(0));

        verify(taskManagementService).timers(eq(901L), eq(ADMIN_ID), eq(EmployeeRole.ADMIN), any());
    }

    @Test
    void adminCanAssignTaskAndReadAssignmentComments() throws Exception {
        when(taskManagementService.listTaskAssignments(eq(12L), any()))
                .thenReturn(new TaskPageResponse<>(java.util.List.of(), 0, 20, 0, 0));
        when(taskManagementService.assign(eq(12L), any(), eq(ADMIN_ID)))
                .thenReturn(assignmentResponse(TaskAssignmentStatus.TODO));
        when(taskManagementService.comments(eq(901L), eq(ADMIN_ID), eq(EmployeeRole.ADMIN), any()))
                .thenReturn(new TaskPageResponse<>(java.util.List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/tasks/12/assignments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(post("/api/v1/tasks/12/assignments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeId\":42,\"scheduledFor\":\"2026-12-05\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.taskTitleSnapshot").value("Prepare release notes"));

        mockMvc.perform(get("/api/v1/tasks/assignments/901/comments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void employeeCanReadAndUpdateOwnAssignmentsAndComments() throws Exception {
        TaskCommentResponse comment = new TaskCommentResponse(
                1001L,
                901L,
                EMPLOYEE_ID,
                "Test User",
                "Ready for review.",
                LocalDateTime.parse("2026-12-05T20:00:00")
        );
        when(taskManagementService.myAssignments(eq(EMPLOYEE_ID), any(), any(), any(), any()))
                .thenReturn(assignmentPage());
        when(taskManagementService.changeStatus(
                eq(901L),
                eq(TaskAssignmentStatus.IN_PROGRESS),
                eq(EMPLOYEE_ID),
                eq(EmployeeRole.EMPLOYEE)
        )).thenReturn(assignmentResponse(TaskAssignmentStatus.IN_PROGRESS));
        when(taskManagementService.addComment(
                eq(901L),
                eq("Ready for review."),
                eq(EMPLOYEE_ID),
                eq(EmployeeRole.EMPLOYEE)
        )).thenReturn(comment);
        when(taskManagementService.comments(eq(901L), eq(EMPLOYEE_ID), eq(EmployeeRole.EMPLOYEE), any()))
                .thenReturn(new TaskPageResponse<>(java.util.List.of(comment), 0, 20, 1, 1));
        when(taskManagementService.timers(eq(901L), eq(EMPLOYEE_ID), eq(EmployeeRole.EMPLOYEE), any()))
                .thenReturn(new TaskPageResponse<>(java.util.List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/employee/tasks/assignments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(
                        "/api/v1/employee/tasks/assignments/901/status")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(post("/api/v1/employee/tasks/assignments/901/comments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"commentText\":\"Ready for review.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.commentText").value("Ready for review."));

        mockMvc.perform(get("/api/v1/employee/tasks/assignments/901/comments")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].commentText").value("Ready for review."));

        mockMvc.perform(get("/api/v1/employee/tasks/assignments/901/timers")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void employeeCanReadAndStopActiveTimer() throws Exception {
        TaskTimerResponse timer = new TaskTimerResponse(
                501L,
                901L,
                701L,
                LocalDateTime.parse("2026-12-05T19:00:00"),
                LocalDateTime.parse("2026-12-05T19:30:00"),
                null,
                null,
                1800
        );
        when(taskTimerService.active(EMPLOYEE_ID)).thenReturn(java.util.Optional.of(timer), java.util.Optional.empty());
        when(taskTimerService.stop(EMPLOYEE_ID, 501L)).thenReturn(timer);

        mockMvc.perform(get("/api/v1/task-timers/active")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(501));

        mockMvc.perform(get("/api/v1/task-timers/active")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/v1/task-timers/501/stop")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationSeconds").value(1800));
    }

    @Test
    void taskTimerStartRequiresCsrfAndEmployeeRole() throws Exception {
        mockMvc.perform(post("/api/v1/task-timers")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskAssignmentId\":901}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/task-timers")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskAssignmentId\":901}"))
                .andExpect(status().isForbidden());

        verify(taskTimerService, never()).start(EMPLOYEE_ID, 901L);
    }

    private AccountPrincipal principal(EmployeeRole role) {
        Long id = role == EmployeeRole.ADMIN ? ADMIN_ID : EMPLOYEE_ID;
        return new AccountPrincipal(id, role.name().toLowerCase(), "Test User", role, false);
    }

    private TaskAssignmentResponse assignmentResponse(TaskAssignmentStatus status) {
        return new TaskAssignmentResponse(
                901L,
                12L,
                "Prepare release notes",
                null,
                null,
                TaskPriority.MEDIUM,
                null,
                EMPLOYEE_ID,
                "Test User",
                java.time.LocalDate.of(2026, 12, 5),
                status,
                ADMIN_ID,
                LocalDateTime.parse("2026-12-05T19:00:00"),
                LocalDateTime.parse("2026-12-05T19:00:00"),
                null,
                false,
                0,
                null,
                null,
                null,
                false
        );
    }

    private TaskAssignmentPageResponse assignmentPage() {
        return new TaskAssignmentPageResponse(
                java.util.List.of(),
                0,
                20,
                0,
                0,
                new TaskAssignmentTabCounts(0, 0, 0)
        );
    }

    private AdminTaskResponse adminTaskResponse() {
        return new AdminTaskResponse(
                12L,
                "Prepare release notes",
                null,
                null,
                TaskPriority.MEDIUM,
                TaskRecurrence.NONE,
                null,
                null,
                false,
                ADMIN_ID,
                LocalDateTime.parse("2026-12-05T20:00:00"),
                LocalDateTime.parse("2026-12-05T20:00:00"),
                901L,
                EMPLOYEE_ID,
                "Ada Lovelace",
                "EMP-42",
                "TODO",
                false,
                false
        );
    }

    private TaskAssignmentResponse completedAssignmentResponse() {
        return new TaskAssignmentResponse(
                901L,
                12L,
                "Prepare release notes",
                null,
                null,
                TaskPriority.MEDIUM,
                null,
                EMPLOYEE_ID,
                "Test User",
                java.time.LocalDate.of(2026, 12, 5),
                TaskAssignmentStatus.DONE,
                ADMIN_ID,
                LocalDateTime.parse("2026-12-05T19:00:00"),
                LocalDateTime.parse("2026-12-05T20:00:00"),
                null,
                false,
                1800,
                LocalDateTime.parse("2026-12-05T20:00:00"),
                ADMIN_ID,
                null,
                false
        );
    }

    private TaskAssignmentResponse sentBackAssignmentResponse() {
        return new TaskAssignmentResponse(
                901L,
                12L,
                "Prepare release notes",
                null,
                null,
                TaskPriority.MEDIUM,
                null,
                EMPLOYEE_ID,
                "Test User",
                java.time.LocalDate.of(2026, 12, 5),
                TaskAssignmentStatus.TODO,
                ADMIN_ID,
                LocalDateTime.parse("2026-12-05T19:00:00"),
                LocalDateTime.parse("2026-12-05T20:00:00"),
                null,
                false,
                1800,
                null,
                null,
                "Please redo",
                false
        );
    }

    private MockHttpSession authenticatedSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(
                AbsoluteSessionExpirationFilter.SESSION_STARTED_AT_ATTRIBUTE,
                System.currentTimeMillis()
        );
        return session;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class
    })
    @Import({
            SecurityConfiguration.class,
            TaskController.class,
            EmployeeTaskController.class,
            TaskTimerController.class,
            GlobalExceptionHandler.class,
            TestConfiguration.class
    })
    static class TestApplication {
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestConfiguration {
        @Bean
        AuthenticationProvider authenticationProvider() {
            return org.mockito.Mockito.mock(AuthenticationProvider.class);
        }

        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        TaskManagementService taskManagementService() {
            return org.mockito.Mockito.mock(TaskManagementService.class);
        }

        @Bean
        TaskTimerService taskTimerService() {
            return org.mockito.Mockito.mock(TaskTimerService.class);
        }

        @Bean
        TaskExtensionService taskExtensionService() {
            return org.mockito.Mockito.mock(TaskExtensionService.class);
        }

        @Bean
        CompanyPeriodResolver companyPeriodResolver() {
            return new CompanyPeriodResolver(
                    java.time.Clock.fixed(java.time.Instant.parse("2026-12-05T04:00:00Z"),
                            java.time.ZoneOffset.UTC),
                    "Asia/Kolkata"
            );
        }
    }
}
