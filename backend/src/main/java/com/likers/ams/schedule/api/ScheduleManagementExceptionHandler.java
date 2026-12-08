package com.likers.ams.schedule.api;

import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.schedule.ScheduleConflictException;
import com.likers.ams.schedule.ScheduleAssignmentNotFoundException;
import com.likers.ams.schedule.ScheduleConfigurationException;
import com.likers.ams.schedule.ScheduleNotFoundException;
import com.likers.ams.schedule.ScheduleValidationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = ScheduleController.class)
public class ScheduleManagementExceptionHandler {
    @ExceptionHandler({
            ScheduleNotFoundException.class,
            ScheduleAssignmentNotFoundException.class,
            EmployeeNotFoundException.class
    })
    public ResponseEntity<ScheduleError> handleNotFound(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ScheduleError("SCHEDULE_RESOURCE_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler({ScheduleConflictException.class, DataIntegrityViolationException.class})
    public ResponseEntity<ScheduleError> handleConflict(RuntimeException exception) {
        String message = exception instanceof ScheduleConflictException
                ? exception.getMessage()
                : "A schedule or assignment conflicts with existing data.";
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ScheduleError("SCHEDULE_CONFLICT", message));
    }

    @ExceptionHandler(ScheduleConfigurationException.class)
    public ResponseEntity<ScheduleError> handleConfiguration(ScheduleConfigurationException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ScheduleError("SCHEDULE_CONFIGURATION_REQUIRED", exception.getMessage()));
    }

    @ExceptionHandler({ScheduleValidationException.class, MethodArgumentNotValidException.class})
    public ResponseEntity<ScheduleError> handleInvalidRequest(Exception exception) {
        String message = exception instanceof ScheduleValidationException
                ? exception.getMessage()
                : "Check the schedule fields and try again.";
        return ResponseEntity.badRequest().body(new ScheduleError("VALIDATION_FAILED", message));
    }
}
