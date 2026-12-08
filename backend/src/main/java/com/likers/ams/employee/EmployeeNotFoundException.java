package com.likers.ams.employee;

public class EmployeeNotFoundException extends RuntimeException {
    public EmployeeNotFoundException(Long employeeId) {
        super("Employee " + employeeId + " was not found.");
    }
}
