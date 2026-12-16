package com.likers.ams.task;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TaskAssignmentRepository extends JpaRepository<TaskAssignment, Long> {
    Page<TaskAssignment> findByTask_Id(Long taskId, Pageable pageable);

    Page<TaskAssignment> findByEmployee_Id(Long employeeId, Pageable pageable);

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
}
