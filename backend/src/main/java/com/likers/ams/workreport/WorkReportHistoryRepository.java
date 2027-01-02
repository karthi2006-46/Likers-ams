package com.likers.ams.workreport;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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

    /** Admin list: stable order report_date DESC, sent_at_utc DESC, id DESC. */
    Page<WorkReportHistory> findByReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );

    /** Admin list filtered to one employee, with the same stable order. */
    Page<WorkReportHistory> findByEmployeeIdAndReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
            Long employeeId,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );

    /** Single query for the selected period's summary counts. */
    @Query("""
            select report from WorkReportHistory report
            where report.reportDate between :from and :to
              and (:employeeId is null or report.employeeId = :employeeId)
            """)
    List<WorkReportHistory> findForSummary(
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("employeeId") Long employeeId
    );

    /** Employee ids that already have a stored report on one company-local date. */
    @Query("select distinct report.employeeId from WorkReportHistory report where report.reportDate = :date")
    List<Long> findEmployeeIdsByReportDate(@Param("date") LocalDate date);
}
