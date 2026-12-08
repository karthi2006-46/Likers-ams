package com.likers.ams.attendance.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AttendanceReviewFlagRequest(@NotBlank @Size(max = 500) String reason) {
}
