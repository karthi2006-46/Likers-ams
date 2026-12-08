package com.likers.ams.task;

public class TaskNotFoundException extends RuntimeException {
    public TaskNotFoundException(Long id) {
        super("Task resource " + id + " was not found.");
    }
}
