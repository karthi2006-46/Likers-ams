package com.likers.ams.attendance;

import com.likers.ams.holiday.HolidayRepository;
import com.likers.ams.leave.ScheduledLeaveRepository;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AttendanceCalendarServiceTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-12-10T04:00:00Z"), ZoneOffset.UTC); // 09:30 IST

    private ScheduleManagementService schedules;
    private AttendanceCalendarService service;

    @BeforeEach
    void setUp() {
        schedules = mock(ScheduleManagementService.class);
        service = new AttendanceCalendarService(
                schedules,
                mock(ScheduledLeaveRepository.class),
                mock(HolidayRepository.class),
                CLOCK,
                "Asia/Kolkata"
        );
    }

    @Test
    void aPastWorkdayKeepsTheOriginalInactiveSchedule() {
        ScheduleResponse inactive = schedule(false, 9, 18, 450, 15, 45);
        when(schedules.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 1)))
                .thenReturn(Optional.of(inactive));

        ScheduleResponse resolved = service.scheduleFor(EMPLOYEE_ID, LocalDate.of(2026, 12, 1));

        assertThat(resolved).isSameAs(inactive);
        assertThat(resolved.fixedStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(resolved.fixedEndTime()).isEqualTo(LocalTime.of(18, 0));
        assertThat(resolved.gracePeriodMinutes()).isEqualTo(15);
        assertThat(resolved.requiredMinutes()).isEqualTo(450);
        assertThat(resolved.breakAllowanceMinutes()).isEqualTo(45);
    }

    @Test
    void todayAndFutureDaysDoNotUseAnInactiveSchedule() {
        when(schedules.resolveForEmployeeWorkday(eq(EMPLOYEE_ID), any()))
                .thenReturn(Optional.of(schedule(false, 9, 18, 450, 15, 45)));

        assertThat(service.scheduleFor(EMPLOYEE_ID, LocalDate.of(2026, 12, 10))).isNull();
        assertThat(service.scheduleFor(EMPLOYEE_ID, LocalDate.of(2026, 12, 11))).isNull();
    }

    @Test
    void noAssignmentMeansNoSchedule() {
        when(schedules.resolveForEmployeeWorkday(EMPLOYEE_ID, LocalDate.of(2026, 12, 1)))
                .thenReturn(Optional.empty());

        assertThat(service.scheduleFor(EMPLOYEE_ID, LocalDate.of(2026, 12, 1))).isNull();
        assertThat(new AttendanceCalculationService()
                .calculate(null, AttendanceDayType.WORKING_DAY, List.of(), List.of(),
                        java.time.ZoneId.of("Asia/Kolkata"), Instant.parse("2026-12-01T04:00:00Z"))
                .scheduleMissing()).isTrue();
    }

    private ScheduleResponse schedule(
            boolean active, int startHour, int endHour, int requiredMinutes,
            int graceMinutes, int breakAllowanceMinutes
    ) {
        return new ScheduleResponse(
                17L, "Shift", ScheduleType.FIXED,
                LocalTime.of(startHour, 0), LocalTime.of(endHour, 0),
                requiredMinutes, null, null, graceMinutes, breakAllowanceMinutes,
                List.of(1, 2, 3, 4, 5), active,
                LocalDateTime.of(2026, 1, 1, 0, 0), LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }
}
