package com.likers.ams.attendance;

import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SignInHookTest {
    private final AttendanceManagementService attendanceManagementService =
            mock(AttendanceManagementService.class);
    private final SignInHook hook = new SignInHook(attendanceManagementService);

    @Test
    void clockInFailureNeverPropagatesToTheLoginCaller() {
        doThrow(new IllegalStateException("database unavailable"))
                .when(attendanceManagementService).signIn(42L, false);

        hook.onSignIn(42L);

        verify(attendanceManagementService).signIn(42L, false);
    }

    @Test
    void dashboardLoadUsesRetryMode() {
        hook.onDashboardLoad(42L);

        verify(attendanceManagementService).signIn(42L, true);
    }
}
