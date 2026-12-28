package com.likers.ams.schedule;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.holiday.Holiday;
import com.likers.ams.holiday.HolidayRepository;
import com.likers.ams.holiday.HolidayScope;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Proves the real JPQL hides inactive rows and physical delete removes child rows. */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:scheduledelete;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ScheduleHolidayDeleteQueryTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 5, 12, 0);

    @Autowired private ScheduleRepository scheduleRepository;
    @Autowired private HolidayRepository holidayRepository;
    @Autowired private EmployeeAccountRepository employeeAccountRepository;
    @Autowired private EntityManager entityManager;

    @Test
    void inactiveSchedulesAndHolidaysAreNeverReturnedByListQueries() {
        Schedule activeSchedule = schedule("Active shift", true);
        schedule("Deleted shift", false);
        Holiday activeHoliday = holiday("Active day", true);
        holiday("Deleted day", false);

        assertThat(scheduleRepository.searchSchedules(PageRequest.of(0, 100)).getContent())
                .extracting(Schedule::getId)
                .containsExactly(activeSchedule.getId());
        assertThat(holidayRepository.searchHolidays(null, null, PageRequest.of(0, 100)).getContent())
                .extracting(Holiday::getId)
                .containsExactly(activeHoliday.getId());
    }

    @Test
    void physicalScheduleDeleteRemovesWorkingDayRowsInTheSameTransaction() {
        Schedule schedule = schedule("Unassigned shift", true);
        Long scheduleId = schedule.getId();
        entityManager.flush();

        assertThat(workingDayCount(scheduleId)).isGreaterThan(0);

        schedule.getWorkingDays().clear();
        scheduleRepository.delete(schedule);
        entityManager.flush();
        entityManager.clear();

        assertThat(scheduleRepository.findById(scheduleId)).isEmpty();
        assertThat(workingDayCount(scheduleId)).isZero();
    }

    @Test
    void physicalHolidayDeleteRemovesScopeRowsInTheSameTransaction() {
        EmployeeAccount employee = employeeAccountRepository.saveAndFlush(account());
        Holiday holiday = holiday("Unused day", true);
        HolidayScope scope = new HolidayScope();
        scope.setHoliday(holiday);
        scope.setEmployee(employee);
        holiday.getScopes().add(scope);
        holidayRepository.saveAndFlush(holiday);
        Long holidayId = holiday.getId();

        assertThat(scopeCount(holidayId)).isEqualTo(1);

        holiday.getScopes().clear();
        holidayRepository.delete(holiday);
        entityManager.flush();
        entityManager.clear();

        assertThat(holidayRepository.findById(holidayId)).isEmpty();
        assertThat(scopeCount(holidayId)).isZero();
    }

    private int workingDayCount(Long scheduleId) {
        var query = entityManager.createNativeQuery(
                "select count(*) from schedule_working_day where schedule_id = :id");
        query.setParameter("id", scheduleId);
        return ((Number) query.getSingleResult()).intValue();
    }

    private int scopeCount(Long holidayId) {
        var query = entityManager.createNativeQuery(
                "select count(*) from holiday_scope where holiday_id = :id");
        query.setParameter("id", holidayId);
        return ((Number) query.getSingleResult()).intValue();
    }

    private Schedule schedule(String name, boolean active) {
        Schedule schedule = new Schedule();
        schedule.setName(name);
        schedule.setScheduleType(ScheduleType.FIXED);
        schedule.setFixedStartTime(LocalTime.of(9, 0));
        schedule.setFixedEndTime(LocalTime.of(17, 0));
        schedule.setWorkingDays(Set.of(1, 2, 3));
        schedule.setActive(active);
        schedule.setCreatedAtUtc(NOW);
        schedule.setUpdatedAtUtc(NOW);
        return scheduleRepository.saveAndFlush(schedule);
    }

    private Holiday holiday(String name, boolean active) {
        Holiday holiday = new Holiday();
        holiday.setName(name);
        holiday.setHolidayDate(LocalDate.of(2027, 1, 1));
        holiday.setHolidayType("Local");
        holiday.setAppliesGlobally(true);
        holiday.setActive(active);
        holiday.setCreatedBy(account());
        holiday.setCreatedAtUtc(NOW);
        holiday.setUpdatedAtUtc(NOW);
        return holidayRepository.saveAndFlush(holiday);
    }

    private EmployeeAccount account() {
        EmployeeAccount account = new EmployeeAccount();
        account.setLoginId("admin-" + System.nanoTime());
        account.setEmployeeCode("ADM-" + System.nanoTime());
        account.setEmail("admin" + System.nanoTime() + "@example.com");
        account.setFirstName("Admin");
        account.setLastName("User");
        account.setRole(EmployeeRole.ADMIN);
        account.setPasswordHash("hash");
        account.setMustChangePassword(false);
        account.setActive(true);
        account.setCreatedAtUtc(NOW);
        account.setUpdatedAtUtc(NOW);
        return employeeAccountRepository.saveAndFlush(account);
    }
}
