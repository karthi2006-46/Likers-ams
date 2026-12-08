package com.likers.ams.employee.api;

import jakarta.validation.constraints.NotNull;

public record EmployeeActiveRequest(@NotNull Boolean active) {
}
