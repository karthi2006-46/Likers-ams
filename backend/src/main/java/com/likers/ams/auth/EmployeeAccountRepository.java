package com.likers.ams.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Optional;

public interface EmployeeAccountRepository extends JpaRepository<EmployeeAccount, Long> {
    String ADMIN_BOOTSTRAP_LOCK_NAME = "likers_ams_admin_bootstrap";

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select account from EmployeeAccount account where lower(account.loginId) = lower(:loginId)")
    Optional<EmployeeAccount> findByLoginIdForUpdate(@Param("loginId") String loginId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select account from EmployeeAccount account where account.id = :id")
    Optional<EmployeeAccount> findByIdForUpdate(@Param("id") Long id);

    @Query(value = "SELECT GET_LOCK('" + ADMIN_BOOTSTRAP_LOCK_NAME + "', 0)", nativeQuery = true)
    Integer acquireAdminBootstrapLock();

    @Query(value = "SELECT RELEASE_LOCK('" + ADMIN_BOOTSTRAP_LOCK_NAME + "')", nativeQuery = true)
    Integer releaseAdminBootstrapLock();

    boolean existsByRole(EmployeeRole role);

    boolean existsByLoginIdIgnoreCase(String loginId);

    boolean existsByEmployeeCodeIgnoreCase(String employeeCode);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByLoginIdIgnoreCaseAndIdNot(String loginId, Long id);

    boolean existsByEmployeeCodeIgnoreCaseAndIdNot(String employeeCode, Long id);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, Long id);

    @Query("""
            select account from EmployeeAccount account
            where account.role = com.likers.ams.auth.EmployeeRole.EMPLOYEE
              and (:active is null or account.active = :active)
              and (:search is null
                   or lower(account.loginId) like lower(concat('%', :search, '%'))
                   or lower(account.employeeCode) like lower(concat('%', :search, '%'))
                   or lower(account.email) like lower(concat('%', :search, '%'))
                   or lower(account.firstName) like lower(concat('%', :search, '%'))
                   or lower(account.lastName) like lower(concat('%', :search, '%'))
                   or lower(account.department) like lower(concat('%', :search, '%'))
                   or lower(account.designation) like lower(concat('%', :search, '%')))
            """)
    Page<EmployeeAccount> searchEmployees(
            @Param("search") String search,
            @Param("active") Boolean active,
            Pageable pageable
    );

    Page<EmployeeAccount> findByRoleAndActiveTrue(EmployeeRole role, Pageable pageable);
}
