package com.likers.ams.task;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
