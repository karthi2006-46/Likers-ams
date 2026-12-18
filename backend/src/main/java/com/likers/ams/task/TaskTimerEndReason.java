package com.likers.ams.task;

public enum TaskTimerEndReason {
    MANUAL,
    BREAK,
    CLOCK_OUT,
    AUTO_CLOSE;

    public String label() {
        return switch (this) {
            case CLOCK_OUT -> "Stopped at sign-out";
            case BREAK -> "Paused for break";
            case MANUAL -> "Stopped manually";
            case AUTO_CLOSE -> "Auto-closed";
        };
    }
}
