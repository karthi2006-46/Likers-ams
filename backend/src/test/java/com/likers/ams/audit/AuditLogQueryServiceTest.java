package com.likers.ams.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditLogQueryServiceTest {
    @Mock
    private AuditLogRepository auditLogRepository;

    private AuditLogQueryService service;

    @BeforeEach
    void setUp() {
        service = new AuditLogQueryService(auditLogRepository);
    }

    @Test
    void searchAppliesInclusiveUtcDateFiltersAndReturnsAuditDetails() {
        LocalDate from = LocalDate.parse("2026-12-01");
        LocalDate to = LocalDate.parse("2026-12-05");
        PageRequest pageable = PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "occurredAtUtc"));
        AuditLog record = new AuditLog(
                9L,
                "ATTENDANCE_CORRECTED",
                "ATTENDANCE_SESSION",
                "701",
                LocalDateTime.parse("2026-12-05T10:00:00"),
                java.util.Map.of("clockOutAtUtc", "2026-12-05T04:00:00"),
                java.util.Map.of("clockOutAtUtc", "2026-12-05T04:30:00"),
                "Verified against records"
        );
        when(auditLogRepository.search(
                LocalDateTime.parse("2026-12-01T00:00:00"),
                LocalDateTime.parse("2026-12-06T00:00:00"),
                9L,
                "ATTENDANCE_CORRECTED",
                "ATTENDANCE_SESSION",
                pageable
        )).thenReturn(new PageImpl<>(List.of(record), pageable, 1));

        AuditLogPageResponse result = service.search(
                from, to, 9L, "ATTENDANCE_CORRECTED", "ATTENDANCE_SESSION", pageable
        );

        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.content()).singleElement().satisfies(entry -> {
            assertThat(entry.actorId()).isEqualTo(9L);
            assertThat(entry.reason()).isEqualTo("Verified against records");
            assertThat(entry.beforeValues()).containsEntry("clockOutAtUtc", "2026-12-05T04:00:00");
            assertThat(entry.afterValues()).containsEntry("clockOutAtUtc", "2026-12-05T04:30:00");
        });
        verify(auditLogRepository).search(
                LocalDateTime.parse("2026-12-01T00:00:00"),
                LocalDateTime.parse("2026-12-06T00:00:00"),
                9L,
                "ATTENDANCE_CORRECTED",
                "ATTENDANCE_SESSION",
                pageable
        );
    }

    @Test
    void rejectsReversedDateRangeBeforeQuerying() {
        assertThatThrownBy(() -> service.search(
                LocalDate.parse("2026-12-06"),
                LocalDate.parse("2026-12-01"),
                null,
                null,
                null,
                PageRequest.of(0, 50)
        )).isInstanceOf(IllegalArgumentException.class);
    }
}
