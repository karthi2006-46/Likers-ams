package com.likers.ams.schedule;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ScheduleAssignmentRepository extends JpaRepository<ScheduleAssignment, Long> {
    @Query("""
            select assignment from ScheduleAssignment assignment
            where assignment.employee.id = :employeeId
              and (:excludeId is null or assignment.id <> :excludeId)
              and (:effectiveTo is null or assignment.effectiveFrom <= :effectiveTo)
              and (assignment.effectiveTo is null or assignment.effectiveTo >= :effectiveFrom)
            """)
    List<ScheduleAssignment> findOverlappingAssignments(
            @Param("employeeId") Long employeeId,
            @Param("effectiveFrom") LocalDate effectiveFrom,
            @Param("effectiveTo") LocalDate effectiveTo,
            @Param("excludeId") Long excludeId
    );

    List<ScheduleAssignment> findBySchedule_IdOrderByEffectiveFromDescIdDesc(Long scheduleId);

    @Query("""
            select assignment from ScheduleAssignment assignment
            where assignment.employee.id = :employeeId
              and assignment.effectiveFrom <= :workday
              and (assignment.effectiveTo is null or assignment.effectiveTo >= :workday)
            """)
    Optional<ScheduleAssignment> findEffectiveAssignment(
            @Param("employeeId") Long employeeId,
            @Param("workday") LocalDate workday
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select assignment from ScheduleAssignment assignment where assignment.id = :id")
    Optional<ScheduleAssignment> findByIdForUpdate(@Param("id") Long id);

    boolean existsBySchedule_Id(Long scheduleId);

    @Query("""
            select count(assignment) from ScheduleAssignment assignment
            where assignment.schedule.id = :scheduleId
              and (assignment.effectiveTo is null or assignment.effectiveTo >= :today)
            """)
    long countActiveAssignments(
            @Param("scheduleId") Long scheduleId,
            @Param("today") LocalDate today
    );
}
