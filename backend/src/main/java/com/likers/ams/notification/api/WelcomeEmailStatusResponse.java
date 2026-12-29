package com.likers.ams.notification.api;

/** Admin-facing status of the password-free welcome email notification. */
public record WelcomeEmailStatusResponse(String status, String message) {
}
