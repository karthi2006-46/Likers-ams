package com.likers.ams.holiday;

import com.likers.ams.attendance.AttendanceDayResultRepository;
import com.likers.ams.attendance.AttendanceDayStatus;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.holiday.api.HolidayRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HolidayManagementServiceTest {
    private static final Long ADMIN_ID = 7L;
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long HOLIDAY_ID = 23L;
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private HolidayRepository holidayRepository;
    @Mock
    private AttendanceDayResultRepository attendanceDayResultRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuditLogService auditLogService;

    private HolidayManagementService service;

    @BeforeEach
    void setUp() {
        service = new HolidayManagementService(
                holidayRepository,
                attendanceDayResultRepository,
                employeeAccountRepository,
                auditLogService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void createsEmployeeScopedHolidayAndAuditsItsScope() {
        EmployeeAccount employee = employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        when(employeeAccountRepository.findAllById(List.of(EMPLOYEE_ID))).thenReturn(List.of(employee));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID)).thenReturn(employee(ADMIN_ID, EmployeeRole.ADMIN));
        when(holidayRepository.save(any(Holiday.class))).thenAnswer(invocation -> {
            Holiday holiday = invocation.getArgument(0);
            holiday.setId(HOLIDAY_ID);
            return holiday;
        });

        var response = service.create(scopedHolidayRequest(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(HOLIDAY_ID);
        assertThat(response.appliesGlobally()).isFalse();
        assertThat(response.employees()).extracting("id").containsExactly(EMPLOYEE_ID);
        ArgumentCaptor<Holiday> holidayCaptor = ArgumentCaptor.forClass(Holiday.class);
        verify(holidayRepository).save(holidayCaptor.capture());
        assertThat(holidayCaptor.getValue().getCreatedAtUtc())
                .isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("HOLIDAY_CREATED"),
                eq("HOLIDAY"),
                eq(HOLIDAY_ID.toString()),
                eq(null),
                org.mockito.ArgumentMatchers.argThat(values ->
                        List.of(EMPLOYEE_ID).equals(values.get("employeeIds"))
                                && !values.containsKey("password"))
        );
    }

    @Test
    void rejectsScopedHolidayWithoutAnEmployee() {
        HolidayRequest request = new HolidayRequest(
                LocalDate.parse("2027-01-01"),
                "Regional holiday",
                "Regional",
                false,
                List.of()
        );

        assertThatThrownBy(() -> service.create(request, ADMIN_ID))
                .isInstanceOf(HolidayValidationException.class)
                .hasMessageContaining("at least one employee");

        verify(holidayRepository, never()).save(any(Holiday.class));
    }

    @Test
    void rejectsAdministratorAccountsAsHolidayScopeTargets() {
        when(employeeAccountRepository.findAllById(List.of(ADMIN_ID)))
                .thenReturn(List.of(employee(ADMIN_ID, EmployeeRole.ADMIN)));
        HolidayRequest request = new HolidayRequest(
                LocalDate.parse("2027-01-01"),
                "Regional holiday",
                "Regional",
                false,
                List.of(ADMIN_ID)
        );

        assertThatThrownBy(() -> service.create(request, ADMIN_ID))
                .isInstanceOf(HolidayValidationException.class)
                .hasMessageContaining("selected employees are invalid");

        verify(holidayRepository, never()).save(any(Holiday.class));
    }

    @Test
    void deletePhysicallyRemovesAnUnusedHolidayWithItsScopes() {
        Holiday holiday = holiday();
        HolidayScope scope = new HolidayScope();
        scope.setEmployee(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE));
        scope.setHoliday(holiday);
        holiday.getScopes().add(scope);
        when(holidayRepository.findByIdForUpdate(HOLIDAY_ID)).thenReturn(Optional.of(holiday));
        when(attendanceDayResultRepository.existsByWorkdayAndAttendanceStatus(
                LocalDate.parse("2027-01-01"), AttendanceDayStatus.HOLIDAY))
                .thenReturn(false);

        service.delete(HOLIDAY_ID, ADMIN_ID);

        assertThat(holiday.getScopes()).isEmpty();
        verify(holidayRepository).delete(holiday);
        verify(holidayRepository, never()).save(any(Holiday.class));
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("HOLIDAY_DELETED"), eq("HOLIDAY"), eq(HOLIDAY_ID.toString()),
                any(),
                org.mockito.ArgumentMatchers.argThat(values -> "PHYSICAL".equals(values.get("deleteType")))
        );
    }

    @Test
    void deleteSoftDeletesAHolidayUsedByAnAttendanceResult() {
        Holiday holiday = holiday();
        when(holidayRepository.findByIdForUpdate(HOLIDAY_ID)).thenReturn(Optional.of(holiday));
        when(attendanceDayResultRepository.existsByWorkdayAndAttendanceStatus(
                LocalDate.parse("2027-01-01"), AttendanceDayStatus.HOLIDAY))
                .thenReturn(true);
        when(holidayRepository.save(holiday)).thenReturn(holiday);

        service.delete(HOLIDAY_ID, ADMIN_ID);

        assertThat(holiday.isActive()).isFalse();
        verify(holidayRepository, never()).delete(any(Holiday.class));
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("HOLIDAY_DELETED"), eq("HOLIDAY"), eq(HOLIDAY_ID.toString()),
                any(),
                org.mockito.ArgumentMatchers.argThat(values -> "SOFT".equals(values.get("deleteType")))
        );
    }

    @Test
    void listOnlyLoadsActiveHolidays() {
        when(holidayRepository.searchHolidays(org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        service.list(null, null, org.springframework.data.domain.PageRequest.of(0, 20));

        verify(holidayRepository).searchHolidays(null, null,
                org.springframework.data.domain.PageRequest.of(0, 20));
    }

    private Holiday holiday() {
        Holiday holiday = new Holiday();
        holiday.setId(HOLIDAY_ID);
        holiday.setHolidayDate(LocalDate.parse("2027-01-01"));
        holiday.setName("Regional day");
        holiday.setHolidayType("Local");
        holiday.setAppliesGlobally(false);
        holiday.setActive(true);
        return holiday;
    }

    private HolidayRequest scopedHolidayRequest() {
        return new HolidayRequest(
                LocalDate.parse("2027-01-01"),
                " Regional day ",
                " Local ",
                false,
                List.of(EMPLOYEE_ID)
        );
    }

    private EmployeeAccount employee(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setEmployeeCode("EMP-" + id);
        account.setFirstName("Test");
        account.setLastName("Employee");
        return account;
    }
}
