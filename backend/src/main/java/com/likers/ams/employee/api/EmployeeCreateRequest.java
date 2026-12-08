package com.likers.ams.employee.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmployeeCreateRequest(
        @NotBlank @Size(max = 100) String loginId,
        @NotBlank @Size(max = 50) String employeeCode,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @Size(max = 100) String department,
        @Size(max = 100) String designation,
        @NotBlank String initialPassword
) {
}
