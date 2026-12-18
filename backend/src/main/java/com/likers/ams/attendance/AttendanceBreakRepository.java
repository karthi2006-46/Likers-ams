package com.likers.ams.attendance;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

public interface AttendanceBreakRepository extends JpaRepository<AttendanceBreak, Long> {
    Optional<AttendanceBreak> findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(Long employeeId);

    Optional<AttendanceBreak> findByIdAndAttendanceSession_IdAndEmployee_Id(
            Long id,
            Long attendanceSessionId,
            Long employeeId
    );

    List<AttendanceBreak> findByAttendanceSession_IdOrderByStartedAtUtcAsc(Long attendanceSessionId);

    List<AttendanceBreak> findByAttendanceSession_IdInOrderByStartedAtUtcAsc(Collection<Long> attendanceSessionIds);

    List<AttendanceBreak> findByEndedAtUtcIsNull();

    List<AttendanceBreak> findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
            Long employeeId,
            java.time.LocalDate workday
    );
}
