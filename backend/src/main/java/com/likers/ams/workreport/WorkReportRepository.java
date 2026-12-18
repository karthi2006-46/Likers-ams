package com.likers.ams.workreport;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface WorkReportRepository extends JpaRepository<WorkReport, Long> {
    Optional<WorkReport> findByEmployee_IdAndReportDate(Long employeeId, LocalDate reportDate);

    Page<WorkReport> findByEmployee_IdAndReportDateBetweenOrderByReportDateDesc(
            Long employeeId,
            LocalDate from,
            LocalDate to,
            Pageable pageable
    );

    Page<WorkReport> findByReportDateOrderByEmployee_EmployeeCodeAsc(LocalDate reportDate, Pageable pageable);

    Page<WorkReport> findByReportDateAndEmployee_Id(LocalDate reportDate, Long employeeId, Pageable pageable);

    boolean existsByEmployee_IdAndReportDateAndStatus(Long employeeId, LocalDate reportDate, WorkReportStatus status);

    long countByReportDateAndStatus(LocalDate reportDate, WorkReportStatus status);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select report from WorkReport report where report.id = :id")
    Optional<WorkReport> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") Long id);
}
