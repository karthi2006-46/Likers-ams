package com.likers.ams.leave;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LeaveTypeRepository extends JpaRepository<LeaveType, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select leaveType from LeaveType leaveType where leaveType.id = :id")
    Optional<LeaveType> findByIdForUpdate(@Param("id") Long id);

    List<LeaveType> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
