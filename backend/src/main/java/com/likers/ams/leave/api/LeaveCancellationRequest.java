package com.likers.ams.leave.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LeaveCancellationRequest(@NotBlank @Size(max = 1000) String reason) {
}
