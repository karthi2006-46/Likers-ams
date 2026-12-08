package com.likers.ams.schedule;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {
    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select schedule from Schedule schedule where schedule.id = :id")
    Optional<Schedule> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            select schedule from Schedule schedule
            where (:active is null or schedule.active = :active)
            """)
    Page<Schedule> searchSchedules(@Param("active") Boolean active, Pageable pageable);
}
