package com.likers.ams.holiday;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select holiday from Holiday holiday where holiday.id = :id")
    Optional<Holiday> findByIdForUpdate(@Param("id") Long id);

    @EntityGraph(attributePaths = {"scopes", "scopes.employee"})
    @Query("""
            select distinct holiday from Holiday holiday
            where (:active is null or holiday.active = :active)
              and (:fromDate is null or holiday.holidayDate >= :fromDate)
              and (:toDate is null or holiday.holidayDate <= :toDate)
            """)
    Page<Holiday> searchHolidays(
            @Param("active") Boolean active,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            Pageable pageable
    );

    @Query("""
            select count(holiday) > 0 from Holiday holiday
            where holiday.holidayDate = :date
              and holiday.active = true
              and (holiday.appliesGlobally = true
                   or exists (select 1 from HolidayScope scope
                              where scope.holiday = holiday and scope.employee.id = :employeeId))
            """)
    boolean existsApplicableHoliday(@Param("employeeId") Long employeeId, @Param("date") LocalDate date);
}
