package com.likers.ams.task.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TaskCommentRequest(@NotBlank @Size(max = 4000) String commentText) {
}
