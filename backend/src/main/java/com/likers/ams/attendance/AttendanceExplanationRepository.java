package com.likers.ams.attendance;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AttendanceExplanationRepository extends JpaRepository<AttendanceExplanation, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select explanation from AttendanceExplanation explanation where explanation.id = :id")
    Optional<AttendanceExplanation> findByIdForUpdate(@Param("id") Long id);

    Optional<AttendanceExplanation> findFirstByAttendanceDayResult_IdOrderByCreatedAtUtcDesc(Long resultId);

    boolean existsByAttendanceDayResult_IdAndDecision(
            Long resultId,
            AttendanceExplanationDecision decision
    );
}
