package com.likers.ams.task.api;

/** Badge counts for the four assignment tabs, for one period and one scope. */
public record TaskAssignmentTabCounts(
        long inProgress,
        long extensionAndDue,
        long pending
) {
}
