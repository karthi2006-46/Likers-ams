package com.likers.ams.schedule;

public class ScheduleAssignmentNotFoundException extends RuntimeException {
    public ScheduleAssignmentNotFoundException(Long id) {
        super("Schedule assignment " + id + " was not found.");
    }
}
