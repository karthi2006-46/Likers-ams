package com.likers.ams.workreport;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

public interface WorkReportHistoryRepository extends JpaRepository<WorkReportHistory, Long> {
    Page<WorkReportHistory> findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
            Long employeeId,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );

    Optional<WorkReportHistory> findByIdAndEmployeeId(Long id, Long employeeId);

    long countBySentAtUtcBetween(LocalDateTime fromUtc, LocalDateTime toUtc);
}
