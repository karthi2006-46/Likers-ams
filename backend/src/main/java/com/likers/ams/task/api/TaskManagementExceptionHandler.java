package com.likers.ams.task.api;

import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.task.TaskConflictException;
import com.likers.ams.task.TaskNotFoundException;
import com.likers.ams.task.TaskValidationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {
        TaskController.class,
        EmployeeTaskController.class,
        TaskTimerController.class
})
public class TaskManagementExceptionHandler {
    @ExceptionHandler(TaskConflictException.class)
    public ResponseEntity<TaskError> handleConflict(TaskConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new TaskError("TASK_CONFLICT", exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<TaskError> handleDataConflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new TaskError("TASK_CONFLICT", "The task operation conflicts with existing data."));
    }

    @ExceptionHandler(TaskNotFoundException.class)
    public ResponseEntity<TaskError> handleNotFound(TaskNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new TaskError("TASK_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(EmployeeNotFoundException.class)
    public ResponseEntity<TaskError> handleEmployeeNotFound(EmployeeNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new TaskError("EMPLOYEE_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(TaskValidationException.class)
    public ResponseEntity<TaskError> handleValidation(TaskValidationException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new TaskError("TASK_VALIDATION", exception.getMessage()));
    }
}
