package com.likers.ams.settings;

import java.util.Optional;

/**
 * Business Settings read port. Values are company policy configured by the
 * owner; unset means "not configured" and dependent features must behave safely.
 */
public interface BusinessSettings {
    /** Minutes after shift end (or clock-in) before an open session is INCOMPLETE. */
    Optional<Integer> missingSignOutCutoffMinutes();
}
