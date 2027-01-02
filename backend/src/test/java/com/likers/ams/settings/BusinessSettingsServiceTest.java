package com.likers.ams.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BusinessSettingsServiceTest {
    private static final Long ADMIN_ID = 7L;

    @Mock private ApplicationSettingRepository settingRepository;
    @Mock private BusinessPolicyVersionRepository versionRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private AuditLogService auditLogService;

    private BusinessSettingsService service;

    @BeforeEach
    void setUp() {
        service = new BusinessSettingsService(
                settingRepository,
                versionRepository,
                employeeAccountRepository,
                auditLogService,
                new ObjectMapper(),
                Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC),
                "Asia/Kolkata"
        );
    }

    @Test
    void anUnsetCutoffIsNotConfigured() {
        when(settingRepository.findById("MISSING_SIGN_OUT_CUTOFF_MINUTES")).thenReturn(Optional.empty());

        assertThat(service.missingSignOutCutoffMinutes()).isEmpty();
    }

    @Test
    void theCutoffIsReadFromTheStoredJsonValue() {
        ApplicationSetting setting = new ApplicationSetting();
        setting.setSettingKey("MISSING_SIGN_OUT_CUTOFF_MINUTES");
        setting.setSettingValue("120");
        when(settingRepository.findById("MISSING_SIGN_OUT_CUTOFF_MINUTES")).thenReturn(Optional.of(setting));

        assertThat(service.missingSignOutCutoffMinutes()).contains(120);
    }

    @Test
    void updateStoresTheValueWritesHistoryAndAudits() {
        EmployeeAccount admin = new EmployeeAccount();
        admin.setId(ADMIN_ID);
        when(settingRepository.findById("MISSING_SIGN_OUT_CUTOFF_MINUTES")).thenReturn(Optional.empty());
        when(settingRepository.saveAndFlush(any(ApplicationSetting.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(admin);
        when(versionRepository.countByPolicyName("MISSING_SIGN_OUT_CUTOFF_MINUTES")).thenReturn(0L);

        var response = service.update(
                "MISSING_SIGN_OUT_CUTOFF_MINUTES",
                new ObjectMapper().getNodeFactory().numberNode(90),
                ADMIN_ID,
                "Approved by owner"
        );

        assertThat(response.value()).isEqualTo("90");
        verify(versionRepository).save(any(BusinessPolicyVersion.class));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("BUSINESS_SETTING_UPDATED"),
                eq("APPLICATION_SETTING"),
                eq("MISSING_SIGN_OUT_CUTOFF_MINUTES"),
                isNull(),
                anyMap(),
                eq("Approved by owner")
        );
    }

    @Test
    void aNegativeCutoffIsRejected() {
        assertThatThrownBy(() -> service.update(
                "MISSING_SIGN_OUT_CUTOFF_MINUTES",
                new ObjectMapper().getNodeFactory().numberNode(-5),
                ADMIN_ID,
                null
        )).isInstanceOf(SettingsValidationException.class);
    }

    @Test
    void aNonNumericCutoffIsRejected() {
        assertThatThrownBy(() -> service.update(
                "MISSING_SIGN_OUT_CUTOFF_MINUTES",
                new ObjectMapper().getNodeFactory().textNode("soon"),
                ADMIN_ID,
                null
        )).isInstanceOf(SettingsValidationException.class)
                .hasMessageContaining("non-negative whole number");
    }

    @Test
    void removedLegacyWorkReportSettingsAreRejected() {
        for (String key : List.of("WORK_REPORT_LOCK_TIME", "WORK_REPORT_REMINDER_TIME", "WORK_REPORT_DIGEST_TIME")) {
            assertThatThrownBy(() -> service.update(
                    key,
                    new ObjectMapper().getNodeFactory().textNode("18:00"),
                    ADMIN_ID,
                    null
            )).isInstanceOf(SettingsValidationException.class)
                    .hasMessageContaining("Unknown business setting");
        }
    }

    @Test
    void anUnknownKeyIsRejected() {
        assertThatThrownBy(() -> service.update(
                "NOT_A_SETTING",
                new ObjectMapper().getNodeFactory().textNode("x"),
                ADMIN_ID,
                null
        )).isInstanceOf(SettingsValidationException.class);
    }
}
