package com.likers.ams.report;

import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceResponse;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.attendance.AttendanceState;
import com.likers.ams.auth.EmployeeAccount;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
public class AttendanceReportService {
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceManagementService attendanceManagementService;
    private final Clock clock;

    public AttendanceReportService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceManagementService attendanceManagementService,
            Clock clock
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceManagementService = attendanceManagementService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AttendanceReportResponse attendanceReport(
            AttendanceReportPeriod period,
            LocalDate anchorDate,
            Long employeeId
    ) {
        LocalDate from = startDate(period, anchorDate);
        LocalDate to = endDate(period, from);
        List<AttendanceSession> sessions = employeeId == null
                ? attendanceSessionRepository.findByWorkdayBetweenOrderByWorkdayDesc(from, to)
                : attendanceSessionRepository.findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
                        employeeId, from, to
                );
        List<AttendanceResponse> responses = attendanceManagementService.attendanceResponses(sessions);
        Map<Long, SummaryAccumulator> summaries = new TreeMap<>();
        long totalWorkedSeconds = 0;
        long totalBreakSeconds = 0;
        long completedSessions = 0;

        for (int index = 0; index < sessions.size(); index++) {
            AttendanceSession session = sessions.get(index);
            AttendanceResponse response = responses.get(index);
            EmployeeAccount employee = session.getEmployee();
            SummaryAccumulator summary = summaries.computeIfAbsent(
                    employee.getId(),
                    ignored -> new SummaryAccumulator(
                            employee.getId(),
                            employee.getEmployeeCode(),
                            employee.getFirstName() + " " + employee.getLastName()
                    )
            );
            summary.sessionCount++;
            summary.workedSeconds += response.workedSeconds();
            summary.breakSeconds += response.breakSeconds();
            totalWorkedSeconds += response.workedSeconds();
            totalBreakSeconds += response.breakSeconds();
            if (response.state() == AttendanceState.COMPLETED) {
                summary.completedSessionCount++;
                completedSessions++;
            }
        }

        List<EmployeeAttendanceSummary> employees = new ArrayList<>(summaries.size());
        summaries.values().forEach(summary -> employees.add(summary.toResponse()));
        return new AttendanceReportResponse(
                period,
                from,
                to,
                LocalDateTime.ofInstant(clock.instant(), java.time.ZoneOffset.UTC),
                sessions.size(),
                completedSessions,
                totalWorkedSeconds,
                totalBreakSeconds,
                List.copyOf(employees)
        );
    }

    private LocalDate startDate(AttendanceReportPeriod period, LocalDate anchorDate) {
        return switch (period) {
            case DAILY -> anchorDate;
            case WEEKLY -> anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTHLY -> anchorDate.withDayOfMonth(1);
        };
    }

    private LocalDate endDate(AttendanceReportPeriod period, LocalDate from) {
        return switch (period) {
            case DAILY -> from;
            case WEEKLY -> from.plusDays(6);
            case MONTHLY -> from.withDayOfMonth(from.lengthOfMonth());
        };
    }

    private static class SummaryAccumulator {
        private final Long employeeId;
        private final String employeeCode;
        private final String employeeName;
        private long sessionCount;
        private long completedSessionCount;
        private long workedSeconds;
        private long breakSeconds;

        private SummaryAccumulator(Long employeeId, String employeeCode, String employeeName) {
            this.employeeId = employeeId;
            this.employeeCode = employeeCode;
            this.employeeName = employeeName;
        }

        private EmployeeAttendanceSummary toResponse() {
            return new EmployeeAttendanceSummary(
                    employeeId,
                    employeeCode,
                    employeeName,
                    sessionCount,
                    completedSessionCount,
                    workedSeconds,
                    breakSeconds
            );
        }
    }
}
