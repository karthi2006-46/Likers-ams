package com.likers.ams.leave.api;

import jakarta.validation.constraints.NotNull;

public record LeaveTypeActiveRequest(@NotNull Boolean active) {
}
