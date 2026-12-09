package com.likers.ams.employee.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.employee.EmployeeManagementService;
import com.likers.ams.employee.api.EmployeeResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employees/me")
public class EmployeeSelfServiceController {

    private final EmployeeManagementService employeeManagementService;

    public EmployeeSelfServiceController(EmployeeManagementService employeeManagementService) {
        this.employeeManagementService = employeeManagementService;
    }

    @PreAuthorize("hasRole('EMPLOYEE')")
    @GetMapping
    public EmployeeResponse me(@AuthenticationPrincipal AccountPrincipal principal) {
        Long employeeId = principal.getEmployeeId();
        return employeeManagementService.get(employeeId);
    }
}