package com.likers.ams.task;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TaskTimerRepository extends JpaRepository<TaskTimer, Long> {
    Optional<TaskTimer> findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(Long employeeId);

    Optional<TaskTimer> findByIdAndEmployee_Id(Long timerId, Long employeeId);

    List<TaskTimer> findByEmployee_IdAndAttendanceSession_IdOrderByStartedAtUtcAsc(
            Long employeeId,
            Long attendanceSessionId
    );

    Page<TaskTimer> findByTaskAssignment_IdAndEmployee_IdOrderByStartedAtUtcDesc(
            Long assignmentId,
            Long employeeId,
            Pageable pageable
    );

    Page<TaskTimer> findByTaskAssignment_IdOrderByStartedAtUtcDesc(Long assignmentId, Pageable pageable);

    boolean existsByTaskAssignment_Task_IdAndEndedAtUtcIsNull(Long taskId);

    boolean existsByTaskAssignment_IdAndEndedAtUtcIsNull(Long assignmentId);

    java.util.List<TaskTimer> findByTaskAssignment_IdOrderByStartedAtUtcAsc(Long assignmentId);

    @Query("""
            select t.taskAssignment.task.title as title,
                   t.taskAssignment.task.projectName as projectName,
                   t.taskAssignment.task.priority as priority,
                   t.taskAssignment.status as assignmentStatus,
                   t.taskAssignment.id as assignmentId,
                   t.startedAtUtc as startedAtUtc,
                   t.endedAtUtc as endedAtUtc
            from TaskTimer t
            where t.employee.id = :employeeId
              and t.startedAtUtc >= :fromUtc
              and t.startedAtUtc < :toUtc
            order by t.startedAtUtc asc
            """)
    List<DailyTaskTimerRow> findDailyTimerRows(
            @Param("employeeId") Long employeeId,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc
    );

    /** Read-only projection of one task timer; avoids lazy loading outside a transaction. */
    interface DailyTaskTimerRow {
        String getTitle();
        String getProjectName();
        TaskPriority getPriority();
        TaskAssignmentStatus getAssignmentStatus();
        Long getAssignmentId();
        LocalDateTime getStartedAtUtc();
        LocalDateTime getEndedAtUtc();
    }
}
