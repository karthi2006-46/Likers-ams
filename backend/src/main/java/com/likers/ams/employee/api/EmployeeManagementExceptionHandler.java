package com.likers.ams.employee.api;

import com.likers.ams.employee.EmployeeConflictException;
import com.likers.ams.employee.EmployeeNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = EmployeeController.class)
public class EmployeeManagementExceptionHandler {
    @ExceptionHandler(EmployeeNotFoundException.class)
    public ResponseEntity<EmployeeError> handleNotFound(EmployeeNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new EmployeeError("EMPLOYEE_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler({EmployeeConflictException.class, DataIntegrityViolationException.class})
    public ResponseEntity<EmployeeError> handleConflict(RuntimeException exception) {
        String message = exception instanceof EmployeeConflictException
                ? exception.getMessage()
                : "An employee with one of these identifiers already exists.";
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new EmployeeError("EMPLOYEE_CONFLICT", message));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<EmployeeError> handleInvalidRequest(MethodArgumentNotValidException exception) {
        return ResponseEntity.badRequest()
                .body(new EmployeeError("VALIDATION_FAILED", "Check the employee fields and try again."));
    }
}
