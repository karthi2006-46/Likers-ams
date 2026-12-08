package com.likers.ams.leave;

public class LeaveConflictException extends RuntimeException {
    public LeaveConflictException(String message) {
        super(message);
    }
}
