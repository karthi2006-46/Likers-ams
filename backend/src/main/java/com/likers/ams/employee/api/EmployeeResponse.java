package com.likers.ams.employee.api;

import java.time.LocalDateTime;

public record EmployeeResponse(
        Long id,
        String loginId,
        String employeeCode,
        String email,
        String firstName,
        String lastName,
        String department,
        String designation,
        boolean active,
        LocalDateTime createdAtUtc,
        LocalDateTime updatedAtUtc
) {
}
