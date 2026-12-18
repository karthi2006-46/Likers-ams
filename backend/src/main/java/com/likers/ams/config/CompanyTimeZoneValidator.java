package com.likers.ams.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.ZoneId;

/**
 * Fails application startup when the configured company timezone is missing or
 * not a valid IANA zone id. Attendance workday resolution depends on it.
 */
@Component
public class CompanyTimeZoneValidator {
    private static final Logger log = LoggerFactory.getLogger(CompanyTimeZoneValidator.class);

    public CompanyTimeZoneValidator(@Value("${ams.company-time-zone:}") String companyTimeZone) {
        if (companyTimeZone == null || companyTimeZone.isBlank()) {
            throw new IllegalStateException(
                    "ams.company-time-zone must be configured with a valid IANA timezone (for example Asia/Kolkata)."
            );
        }
        try {
            ZoneId.of(companyTimeZone.trim());
        } catch (DateTimeException exception) {
            throw new IllegalStateException(
                    "ams.company-time-zone is not a valid IANA timezone: " + companyTimeZone,
                    exception
            );
        }
        log.info("Company timezone validated: {}", companyTimeZone);
    }
}
