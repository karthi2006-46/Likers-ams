package com.likers.ams.leave;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface ScheduledLeaveRepository extends JpaRepository<ScheduledLeave, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select leave from ScheduledLeave leave where leave.id = :id")
    Optional<ScheduledLeave> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select count(leave) > 0 from ScheduledLeave leave
            where leave.employee.id = :employeeId
              and leave.status = com.likers.ams.leave.ScheduledLeaveStatus.SCHEDULED
              and leave.startsOn <= :endsOn
              and leave.endsOn >= :startsOn
              and (:excludeId is null or leave.id <> :excludeId)
            """)
    boolean existsScheduledOverlap(
            @Param("employeeId") Long employeeId,
            @Param("startsOn") LocalDate startsOn,
            @Param("endsOn") LocalDate endsOn,
            @Param("excludeId") Long excludeId
    );

    @Query("""
            select leave from ScheduledLeave leave
            where (:employeeId is null or leave.employee.id = :employeeId)
              and (:fromDate is null or leave.endsOn >= :fromDate)
              and (:toDate is null or leave.startsOn <= :toDate)
            """)
    Page<ScheduledLeave> search(
            @Param("employeeId") Long employeeId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable
    );
}
