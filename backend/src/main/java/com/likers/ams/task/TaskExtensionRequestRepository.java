package com.likers.ams.task;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TaskExtensionRequestRepository extends JpaRepository<TaskExtensionRequest, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select request from TaskExtensionRequest request where request.id = :id")
    Optional<TaskExtensionRequest> findByIdForUpdate(@Param("id") Long id);

    Page<TaskExtensionRequest> findByEmployee_IdOrderByRequestedAtUtcDesc(Long employeeId, Pageable pageable);

    Page<TaskExtensionRequest> findAllByOrderByRequestedAtUtcDesc(Pageable pageable);

    boolean existsByTaskAssignment_IdAndStatus(Long taskAssignmentId, TaskExtensionStatus status);
}
