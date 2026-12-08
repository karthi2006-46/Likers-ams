package com.likers.ams.leave;

public class LeaveNotFoundException extends RuntimeException {
    public LeaveNotFoundException(Long id) {
        super("Leave record " + id + " was not found.");
    }
}
