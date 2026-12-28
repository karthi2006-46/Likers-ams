package com.likers.ams.task;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskCommentRepository extends JpaRepository<TaskComment, Long> {
    Page<TaskComment> findByTaskAssignment_IdOrderByCreatedAtUtcDesc(Long assignmentId, Pageable pageable);

    java.util.List<TaskComment> findByTaskAssignment_IdOrderByCreatedAtUtcDesc(Long assignmentId);
}
