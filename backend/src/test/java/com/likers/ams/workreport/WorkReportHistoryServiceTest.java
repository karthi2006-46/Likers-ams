package com.likers.ams.workreport;

import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.workreport.api.WorkReportHistoryDetailResponse;
import com.likers.ams.workreport.api.WorkReportHistoryListResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkReportHistoryServiceTest {
    private static final Long EMPLOYEE_ID = 42L;

    @Mock private WorkReportHistoryRepository repository;

    private WorkReportHistoryService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-30T04:00:00Z"), ZoneOffset.UTC);
        service = new WorkReportHistoryService(
                repository, new CompanyPeriodResolver(clock, "Asia/Kolkata"));
    }

    @Test
    void listsOnlyMyReportsWithinPeriodWithStablePagination() {
        WorkReportHistory row = row(7L, LocalDate.of(2026, 12, 29));
        when(repository.findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 12, 28)), eq(LocalDate.of(2027, 1, 3)),
                any()))
                .thenReturn(new PageImpl<>(List.of(row), PageRequest.of(0, 20), 1));

        WorkReportHistoryListResponse result = service.list(
                EMPLOYEE_ID, AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 30), 0, 20);

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().getFirst().id()).isEqualTo(7L);
        assertThat(result.content().getFirst().itemCount()).isEqualTo(2);
        assertThat(result.content().getFirst().completedCount()).isEqualTo(1);
        assertThat(result.totalElements()).isEqualTo(1);
        ArgumentCaptor<org.springframework.data.domain.Pageable> pageCaptor =
                ArgumentCaptor.forClass(org.springframework.data.domain.Pageable.class);
        verify(repository).findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 12, 28)), eq(LocalDate.of(2027, 1, 3)),
                pageCaptor.capture());
        assertThat(pageCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageCaptor.getValue().getPageSize()).isEqualTo(20);
    }

    @Test
    void weeklyStartsOnMondayAndMonthlyUsesMonthEndAndYearlySupportsLeapYear() {
        when(repository.findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                eq(EMPLOYEE_ID), any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of()));

        // 2026-12-30 is a Wednesday; week starts Monday 2026-12-28.
        service.list(EMPLOYEE_ID, AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 30), 0, 20);
        verify(repository).findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 12, 28)), eq(LocalDate.of(2027, 1, 3)), any());

        service.list(EMPLOYEE_ID, AttendanceReportPeriod.MONTHLY, LocalDate.of(2026, 2, 10), 0, 20);
        verify(repository).findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 2, 1)), eq(LocalDate.of(2026, 2, 28)), any());

        service.list(EMPLOYEE_ID, AttendanceReportPeriod.YEARLY, LocalDate.of(2024, 6, 15), 0, 20);
        verify(repository).findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                eq(EMPLOYEE_ID), eq(LocalDate.of(2024, 1, 1)), eq(LocalDate.of(2024, 12, 31)), any());
    }

    @Test
    void detailReturnsStoredItemsStatusesTomorrowPlanAndAttendanceTotals() {
        when(repository.findByIdAndEmployeeId(7L, EMPLOYEE_ID)).thenReturn(Optional.of(row(7L, LocalDate.of(2026, 12, 29))));

        WorkReportHistoryDetailResponse detail = service.detail(EMPLOYEE_ID, 7L);

        assertThat(detail.id()).isEqualTo(7L);
        assertThat(detail.summary()).isEqualTo("Shipped release");
        assertThat(detail.tomorrowPlan()).isEqualTo("Review sign-off");
        assertThat(detail.items()).hasSize(2);
        assertThat(detail.items().getFirst().status()).isEqualTo("COMPLETED");
        assertThat(detail.items().getFirst().minutes()).isEqualTo(45);
        assertThat(detail.items().getLast().status()).isEqualTo("BLOCKED");
        assertThat(detail.attendance().recorded()).isTrue();
        assertThat(detail.attendance().loginTime()).isEqualTo("9h 13m");
        assertThat(detail.attendance().netWorkTime()).isEqualTo("8h 13m");
        assertThat(detail.attendance().lateBy()).isEqualTo("On time");
        assertThat(detail.attendance().overtime()).isEqualTo("0h 13m");
        assertThat(detail.attendance().sessions()).containsExactly("09:02 - 18:15");
    }

    @Test
    void anotherEmployeesReportIdReturns404() {
        when(repository.findByIdAndEmployeeId(7L, EMPLOYEE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(EMPLOYEE_ID, 7L))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }

    private WorkReportHistory row(Long id, LocalDate date) {
        WorkReportHistory history = new WorkReportHistory();
        history.setId(id);
        history.setEmployeeId(EMPLOYEE_ID);
        history.setReportDate(date);
        history.setSummary("Shipped release");
        history.setTomorrowPlan("Review sign-off");
        history.setItemsJson(List.of(
                Map.of("title", "Release", "minutes", 45, "status", "COMPLETED",
                        "note", "Done", "systemStatus", "DONE"),
                Map.of("title", "Integration", "minutes", 0, "status", "BLOCKED",
                        "note", "Waiting", "systemStatus", "ON_HOLD")));
        history.setAttendanceJson(Map.of(
                "recorded", true,
                "scheduleLabel", "General Shift (09:00 - 18:00)",
                "firstSignIn", "09:02",
                "lastSignOut", "18:15",
                "sessions", List.of("09:02 - 18:15"),
                "loginTime", "9h 13m",
                "breakTime", "1h 00m",
                "netWorkTime", "8h 13m",
                "lateBy", "On time",
                "overtime", "0h 13m"));
        history.setSentAtUtc(LocalDateTime.of(2026, 12, 29, 14, 0));
        history.setCreatedAtUtc(LocalDateTime.of(2026, 12, 29, 14, 0));
        return history;
    }
}
