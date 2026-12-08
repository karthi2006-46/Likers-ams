package com.likers.ams.leave.api;

import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.leave.LeaveConflictException;
import com.likers.ams.leave.LeaveNotFoundException;
import com.likers.ams.leave.LeaveValidationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {AdminLeaveController.class, EmployeeLeaveController.class})
public class LeaveManagementExceptionHandler {
    @ExceptionHandler(LeaveConflictException.class)
    public ResponseEntity<LeaveError> handleConflict(LeaveConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new LeaveError("LEAVE_CONFLICT", exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<LeaveError> handleDataConflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new LeaveError("LEAVE_CONFLICT", "The leave operation conflicts with existing data."));
    }

    @ExceptionHandler({LeaveNotFoundException.class, EmployeeNotFoundException.class})
    public ResponseEntity<LeaveError> handleNotFound(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new LeaveError("LEAVE_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(LeaveValidationException.class)
    public ResponseEntity<LeaveError> handleValidation(LeaveValidationException exception) {
        return ResponseEntity.badRequest()
                .body(new LeaveError("LEAVE_VALIDATION", exception.getMessage()));
    }

    public record LeaveError(String code, String message) {
    }
}
