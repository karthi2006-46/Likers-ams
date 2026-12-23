package com.likers.ams.attendance;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AttendanceSessionRepository extends JpaRepository<AttendanceSession, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select session from AttendanceSession session where session.id = :id")
    Optional<AttendanceSession> findByIdForUpdate(@Param("id") Long id);

    Optional<AttendanceSession> findByEmployee_IdAndWorkday(Long employeeId, LocalDate workday);

    List<AttendanceSession> findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(Long employeeId, LocalDate workday);

    boolean existsByEmployee_IdAndWorkday(Long employeeId, LocalDate workday);

    List<AttendanceSession> findByWorkdayAndWasLateTrue(LocalDate workday);

    List<AttendanceSession> findByClockOutAtUtcIsNull();

    Optional<AttendanceSession> findByIdAndEmployee_Id(Long id, Long employeeId);

    Page<AttendanceSession> findByNeedsReviewTrue(Pageable pageable);

    Page<AttendanceSession> findByNeedsReviewTrueAndWorkdayBetween(
            LocalDate from, LocalDate to, Pageable pageable);

    Page<AttendanceSession> findByEmployee_IdAndNeedsReviewTrue(Long employeeId, Pageable pageable);

    Optional<AttendanceSession> findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(Long employeeId);

    Page<AttendanceSession> findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
            Long employeeId,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );

    List<AttendanceSession> findByWorkdayBetweenOrderByWorkdayDesc(LocalDate from, LocalDate to);

    List<AttendanceSession> findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(
            Long employeeId,
            LocalDate from,
            LocalDate to
    );

    List<AttendanceSession> findByWorkdayAndEmployee_IdIn(LocalDate workday, Collection<Long> employeeIds);

    List<AttendanceSession> findByEmployee_IdInAndClockOutAtUtcIsNull(Collection<Long> employeeIds);

        @Query("select s from AttendanceSession s where s.clockInAtUtc is not null and s.clockOutAtUtc is null and s.autoClosedAtUtc is null")
        List<AttendanceSession> findOpenSessionsNotAutoClosed();

    long countByNeedsReviewTrue();
}
