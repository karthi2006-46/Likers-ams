package com.likers.ams.leave.api;

import com.likers.ams.leave.LeavePayTreatment;

public record LeaveTypeResponse(Long id, String name, LeavePayTreatment payTreatment, boolean active) {
}
