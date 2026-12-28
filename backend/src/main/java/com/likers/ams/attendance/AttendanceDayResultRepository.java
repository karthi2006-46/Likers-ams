package com.likers.ams.attendance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

public interface AttendanceDayResultRepository extends JpaRepository<AttendanceDayResult, Long> {
    Optional<AttendanceDayResult> findByEmployee_IdAndWorkday(Long employeeId, java.time.LocalDate workday);

    boolean existsByEmployee_IdAndWorkday(Long employeeId, java.time.LocalDate workday);

    Optional<AttendanceDayResult> findByAttendanceSession_Id(Long attendanceSessionId);

    Page<AttendanceDayResult> findByEmployee_IdAndAttendanceStatus(
            Long employeeId,
            AttendanceDayStatus status,
            Pageable pageable
    );

    boolean existsByWorkdayAndAttendanceStatus(
            java.time.LocalDate workday,
            AttendanceDayStatus status
    );
}
