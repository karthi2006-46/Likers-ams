package com.likers.ams.settings;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.settings.api.BusinessSettingHistoryResponse;
import com.likers.ams.settings.api.BusinessSettingResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * DB-backed Business Settings with append-only version history and audit.
 * Values are JSON; unset keys mean "not configured" (Policy 4.10).
 */
@Service
public class BusinessSettingsService implements BusinessSettings {
    private final ApplicationSettingRepository settingRepository;
    private final BusinessPolicyVersionRepository versionRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String companyTimeZone;

    public BusinessSettingsService(
            ApplicationSettingRepository settingRepository,
            BusinessPolicyVersionRepository versionRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.settingRepository = settingRepository;
        this.versionRepository = versionRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Integer> missingSignOutCutoffMinutes() {
        return settingValue(SettingsKey.MISSING_SIGN_OUT_CUTOFF_MINUTES).flatMap(this::asInteger);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> workReportLockTime() {
        return settingValue(SettingsKey.WORK_REPORT_LOCK_TIME).flatMap(this::asLocalTime);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> workReportReminderTime() {
        return settingValue(SettingsKey.WORK_REPORT_REMINDER_TIME).flatMap(this::asLocalTime);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> workReportDigestTime() {
        return settingValue(SettingsKey.WORK_REPORT_DIGEST_TIME).flatMap(this::asLocalTime);
    }

    @Transactional(readOnly = true)
    public List<BusinessSettingResponse> list() {
        Map<String, ApplicationSetting> current = settingRepository.findAll().stream()
                .collect(Collectors.toMap(ApplicationSetting::getSettingKey, Function.identity()));
        return Arrays.stream(SettingsKey.values())
                .map(key -> BusinessSettingResponse.from(key, current.get(key.name())))
                .toList();
    }

    @Transactional
    public BusinessSettingResponse update(String keyName, JsonNode value, Long actorId, String reason) {
        SettingsKey key = parseKey(keyName);
        validateValue(key, value);
        EmployeeAccount actor = employeeAccountRepository.getReferenceById(actorId);
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        ApplicationSetting setting = settingRepository.findById(key.name()).orElseGet(() -> {
            ApplicationSetting created = new ApplicationSetting();
            created.setSettingKey(key.name());
            return created;
        });
        String before = setting.getSettingValue();
        setting.setSettingValue(value.toString());
        setting.setUpdatedBy(actor);
        setting.setUpdatedAtUtc(now);
        ApplicationSetting saved = settingRepository.saveAndFlush(setting);

        BusinessPolicyVersion version = new BusinessPolicyVersion();
        version.setPolicyName(key.name());
        version.setVersionLabel("v" + (versionRepository.countByPolicyName(key.name()) + 1));
        version.setEffectiveFrom(LocalDate.ofInstant(clock.instant(), ZoneId.of(companyTimeZone)));
        version.setTimezoneId(companyTimeZone);
        version.setPolicyValues(value.toString());
        version.setCreatedBy(actor);
        version.setCreatedAtUtc(now);
        versionRepository.save(version);

        auditLogService.record(
                actorId,
                "BUSINESS_SETTING_UPDATED",
                "APPLICATION_SETTING",
                key.name(),
                before == null ? null : Map.of("value", before),
                Map.of("value", value.toString()),
                reason
        );
        return BusinessSettingResponse.from(key, saved);
    }

    @Transactional(readOnly = true)
    public List<BusinessSettingHistoryResponse> history(String keyName) {
        SettingsKey key = parseKey(keyName);
        return versionRepository.findByPolicyNameOrderByCreatedAtUtcDesc(key.name()).stream()
                .map(BusinessSettingHistoryResponse::from)
                .toList();
    }

    private Optional<Integer> asInteger(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            return node != null && node.isIntegralNumber() ? Optional.of(node.asInt()) : Optional.empty();
        } catch (JsonProcessingException exception) {
            return Optional.empty();
        }
    }

    private Optional<LocalTime> asLocalTime(String json) {
        try {
            JsonNode node = objectMapper.readTree(json);
            return node != null && node.isTextual()
                    ? Optional.of(LocalTime.parse(node.asText()))
                    : Optional.empty();
        } catch (JsonProcessingException | DateTimeParseException exception) {
            return Optional.empty();
        }
    }

    private Optional<String> settingValue(SettingsKey key) {
        return settingRepository.findById(key.name()).map(ApplicationSetting::getSettingValue);
    }

    private void validateValue(SettingsKey key, JsonNode value) {
        if (key.requiresNonNegativeInteger()
                && (!value.isIntegralNumber() || value.asLong() < 0)) {
            throw new SettingsValidationException(
                    key.name() + " must be a non-negative whole number.");
        }
        if (key.requiresLocalTime()) {
            try {
                if (!value.isTextual()) {
                    throw new DateTimeParseException("not text", "", 0);
                }
                LocalTime.parse(value.asText());
            } catch (DateTimeParseException exception) {
                throw new SettingsValidationException(key.name() + " must be a time such as 18:00.");
            }
        }
    }

    private SettingsKey parseKey(String keyName) {
        try {
            return SettingsKey.valueOf(keyName);
        } catch (IllegalArgumentException exception) {
            throw new SettingsValidationException("Unknown business setting: " + keyName);
        }
    }
}
