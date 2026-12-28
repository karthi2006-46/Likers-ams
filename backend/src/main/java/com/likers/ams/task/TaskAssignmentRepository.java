package com.likers.ams.task;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TaskAssignmentRepository extends JpaRepository<TaskAssignment, Long> {
    Page<TaskAssignment> findByTask_Id(Long taskId, Pageable pageable);

    Page<TaskAssignment> findByEmployee_Id(Long employeeId, Pageable pageable);

    Optional<TaskAssignment> findByIdAndEmployee_Id(Long assignmentId, Long employeeId);

    boolean existsByTask_Id(Long taskId);

    @Query("""
            select assignment from TaskAssignment assignment
            where assignment.status <> com.likers.ams.task.TaskAssignmentStatus.DONE
              and assignment.status <> com.likers.ams.task.TaskAssignmentStatus.CANCELLED
              and coalesce(assignment.effectiveDueOn, assignment.task.dueOn) < :today
            """)
    Page<TaskAssignment> findOverdue(@Param("today") java.time.LocalDate today, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select assignment from TaskAssignment assignment where assignment.id = :assignmentId")
    Optional<TaskAssignment> findByIdForUpdate(@Param("assignmentId") Long assignmentId);

    /** All assignments of one task. Needed to enforce the no-re-assign rule. */
    @Query("select assignment from TaskAssignment assignment where assignment.task.id = :taskId")
    List<TaskAssignment> findByTask_Id(@Param("taskId") Long taskId);

    /** Admin task list: the single assignment of a task, including archived tasks. */
    @Query("""
            select assignment from TaskAssignment assignment
            where assignment.task.id in :taskIds
            """)
    List<TaskAssignment> findByTask_IdIn(@Param("taskIds") List<Long> taskIds);

    /** Admin completed list: completed_at_utc inside the UTC period, includes archived tasks. */
    @Query("""
            select assignment from TaskAssignment assignment
            where assignment.completedAtUtc >= :fromUtc
              and assignment.completedAtUtc < :toUtc
            """)
    Page<TaskAssignment> findCompletedInPeriod(
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc,
            Pageable pageable);

    /**
     * Self-service completed history: only the caller's own admin-completed rows
     * (completed_at_utc NOT NULL), including legacy archived DONE rows backfilled
     * by V2 with completed_at_utc = updated_at_utc. Waiting/open rows are excluded.
     */
    @Query("""
            select assignment from TaskAssignment assignment
            where assignment.employee.id = :employeeId
              and assignment.completedAtUtc is not null
              and assignment.completedAtUtc >= :fromUtc
              and assignment.completedAtUtc < :toUtc
            """)
    Page<TaskAssignment> findCompletedByEmployeeInPeriod(
            @Param("employeeId") Long employeeId,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc,
            Pageable pageable);

    // Tabs. Exactly one of taskId / employeeId is set by the service, so the same
    // query serves the Admin (task-scoped) and the employee (own rows only) listings.

    @Query("""
            select assignment from TaskAssignment assignment
            where (:taskId is null or assignment.task.id = :taskId)
              and (:employeeId is null or assignment.employee.id = :employeeId)
              and assignment.completedAtUtc is null
              and assignment.status <> com.likers.ams.task.TaskAssignmentStatus.CANCELLED
              and assignment.scheduledFor <= :periodEnd
              and (assignment.status = com.likers.ams.task.TaskAssignmentStatus.DONE
                   or assignment.status = com.likers.ams.task.TaskAssignmentStatus.IN_PROGRESS
                   or exists (select timer.id from TaskTimer timer
                              where timer.taskAssignment = assignment
                                and timer.endedAtUtc is null))
            """)
    Page<TaskAssignment> findInProgressTab(
            @Param("taskId") Long taskId,
            @Param("employeeId") Long employeeId,
            @Param("periodEnd") LocalDate periodEnd,
            Pageable pageable);

    @Query("""
            select count(assignment) from TaskAssignment assignment
            where (:taskId is null or assignment.task.id = :taskId)
              and (:employeeId is null or assignment.employee.id = :employeeId)
              and assignment.completedAtUtc is null
              and assignment.status <> com.likers.ams.task.TaskAssignmentStatus.CANCELLED
              and assignment.scheduledFor <= :periodEnd
              and (assignment.status = com.likers.ams.task.TaskAssignmentStatus.DONE
                   or assignment.status = com.likers.ams.task.TaskAssignmentStatus.IN_PROGRESS
                   or exists (select timer.id from TaskTimer timer
                              where timer.taskAssignment = assignment
                                and timer.endedAtUtc is null))
            """)
    long countInProgressTab(
            @Param("taskId") Long taskId,
            @Param("employeeId") Long employeeId,
            @Param("periodEnd") LocalDate periodEnd);

    @Query("""
            select assignment from TaskAssignment assignment
            where (:taskId is null or assignment.task.id = :taskId)
              and (:employeeId is null or assignment.employee.id = :employeeId)
              and assignment.completedAtUtc is null
              and assignment.status <> com.likers.ams.task.TaskAssignmentStatus.DONE
              and assignment.status <> com.likers.ams.task.TaskAssignmentStatus.CANCELLED
              and (
                exists (select request.id from TaskExtensionRequest request
                        where request.taskAssignment = assignment
                          and request.status = com.likers.ams.task.TaskExtensionStatus.PENDING
                          and request.requestedAtUtc >= :fromUtc
                          and request.requestedAtUtc < :toUtc)
                or (coalesce(assignment.effectiveDueOn, assignment.task.dueOn) is not null
                    and coalesce(assignment.effectiveDueOn, assignment.task.dueOn) < :today)
              )
            """)
    Page<TaskAssignment> findExtensionAndDueTab(
            @Param("taskId") Long taskId,
            @Param("employeeId") Long employeeId,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc,
            @Param("today") LocalDate today,
            Pageable pageable);

    @Query("""
            select count(assignment) from TaskAssignment assignment
            where (:taskId is null or assignment.task.id = :taskId)
              and (:employeeId is null or assignment.employee.id = :employeeId)
              and assignment.completedAtUtc is null
              and assignment.status <> com.likers.ams.task.TaskAssignmentStatus.DONE
              and assignment.status <> com.likers.ams.task.TaskAssignmentStatus.CANCELLED
              and (
                exists (select request.id from TaskExtensionRequest request
                        where request.taskAssignment = assignment
                          and request.status = com.likers.ams.task.TaskExtensionStatus.PENDING
                          and request.requestedAtUtc >= :fromUtc
                          and request.requestedAtUtc < :toUtc)
                or (coalesce(assignment.effectiveDueOn, assignment.task.dueOn) is not null
                    and coalesce(assignment.effectiveDueOn, assignment.task.dueOn) < :today)
              )
            """)
    long countExtensionAndDueTab(
            @Param("taskId") Long taskId,
            @Param("employeeId") Long employeeId,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc,
            @Param("today") LocalDate today);

    @Query("""
            select assignment from TaskAssignment assignment
            where (:taskId is null or assignment.task.id = :taskId)
              and (:employeeId is null or assignment.employee.id = :employeeId)
              and assignment.status = com.likers.ams.task.TaskAssignmentStatus.TODO
              and assignment.completedAtUtc is null
              and assignment.scheduledFor <= :periodEnd
            """)
    Page<TaskAssignment> findPendingTab(
            @Param("taskId") Long taskId,
            @Param("employeeId") Long employeeId,
            @Param("periodEnd") LocalDate periodEnd,
            Pageable pageable);

    @Query("""
            select count(assignment) from TaskAssignment assignment
            where (:taskId is null or assignment.task.id = :taskId)
              and (:employeeId is null or assignment.employee.id = :employeeId)
              and assignment.status = com.likers.ams.task.TaskAssignmentStatus.TODO
              and assignment.completedAtUtc is null
              and assignment.scheduledFor <= :periodEnd
            """)
    long countPendingTab(
            @Param("taskId") Long taskId,
            @Param("employeeId") Long employeeId,
            @Param("periodEnd") LocalDate periodEnd);
}
