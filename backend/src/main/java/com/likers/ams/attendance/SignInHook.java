package com.likers.ams.attendance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Non-blocking entry point for Policy 4.1 automatic clock-in. A failure here
 * must never block sign-in: it is logged and retried when the dashboard loads
 * ({@code GET /attendance/today}).
 */
@Service
public class SignInHook {
    private static final Logger log = LoggerFactory.getLogger(SignInHook.class);

    private final AttendanceManagementService attendanceManagementService;

    public SignInHook(AttendanceManagementService attendanceManagementService) {
        this.attendanceManagementService = attendanceManagementService;
    }

    /** Called after a successful full authentication (not during a required password change). */
    public void onSignIn(Long employeeId) {
        attempt(employeeId, false);
    }

    /** Called when the dashboard loads; never starts a second session for the day. */
    public void onDashboardLoad(Long employeeId) {
        attempt(employeeId, true);
    }

    private void attempt(Long employeeId, boolean retryOnly) {
        try {
            attendanceManagementService.signIn(employeeId, retryOnly);
        } catch (RuntimeException exception) {
            log.error(
                    "Automatic clock-in ({}) failed for employee {}. It will retry on dashboard load.",
                    retryOnly ? "retry" : "sign-in",
                    employeeId,
                    exception
            );
        }
    }
}
