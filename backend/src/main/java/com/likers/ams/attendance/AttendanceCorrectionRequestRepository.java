package com.likers.ams.attendance;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface AttendanceCorrectionRequestRepository
        extends JpaRepository<AttendanceCorrectionRequest, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select request from AttendanceCorrectionRequest request where request.id = :id")
    Optional<AttendanceCorrectionRequest> findByIdForUpdate(@Param("id") Long id);

    Page<AttendanceCorrectionRequest> findByEmployee_IdOrderByRequestedAtUtcDesc(Long employeeId, Pageable pageable);

    Page<AttendanceCorrectionRequest> findAllByOrderByRequestedAtUtcDesc(Pageable pageable);

    @Query("""
            select request from AttendanceCorrectionRequest request
            where request.requestedAtUtc >= :from and request.requestedAtUtc < :to
            order by case when request.status = com.likers.ams.attendance.CorrectionRequestStatus.PENDING
                          then 0 else 1 end,
                     request.requestedAtUtc desc
            """)
    Page<AttendanceCorrectionRequest> findAdminInRange(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable pageable
    );

    boolean existsByAttendanceSession_IdAndStatus(Long attendanceSessionId, CorrectionRequestStatus status);
}
