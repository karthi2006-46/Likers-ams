package com.likers.ams.schedule;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "schedule")
public class Schedule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120, unique = true)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "schedule_type", nullable = false, length = 24)
    private ScheduleType scheduleType;

    @Column(name = "fixed_start_time")
    private LocalTime fixedStartTime;

    @Column(name = "fixed_end_time")
    private LocalTime fixedEndTime;

    @Column(name = "required_minutes")
    private Integer requiredMinutes;

    @Column(name = "allowed_start_time")
    private LocalTime allowedStartTime;

    @Column(name = "allowed_end_time")
    private LocalTime allowedEndTime;

    @Column(name = "grace_period_minutes")
    private Integer gracePeriodMinutes;

    @Column(name = "break_allowance_minutes")
    private Integer breakAllowanceMinutes;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "schedule_working_day", joinColumns = @JoinColumn(name = "schedule_id"))
    @Column(name = "day_of_week", nullable = false)
    private Set<Integer> workingDays = new LinkedHashSet<>();

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at_utc", nullable = false)
    private LocalDateTime createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private LocalDateTime updatedAtUtc;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public ScheduleType getScheduleType() {
        return scheduleType;
    }

    public void setScheduleType(ScheduleType scheduleType) {
        this.scheduleType = scheduleType;
    }

    public LocalTime getFixedStartTime() {
        return fixedStartTime;
    }

    public void setFixedStartTime(LocalTime fixedStartTime) {
        this.fixedStartTime = fixedStartTime;
    }

    public LocalTime getFixedEndTime() {
        return fixedEndTime;
    }

    public void setFixedEndTime(LocalTime fixedEndTime) {
        this.fixedEndTime = fixedEndTime;
    }

    public Integer getRequiredMinutes() {
        return requiredMinutes;
    }

    public void setRequiredMinutes(Integer requiredMinutes) {
        this.requiredMinutes = requiredMinutes;
    }

    public LocalTime getAllowedStartTime() {
        return allowedStartTime;
    }

    public void setAllowedStartTime(LocalTime allowedStartTime) {
        this.allowedStartTime = allowedStartTime;
    }

    public LocalTime getAllowedEndTime() {
        return allowedEndTime;
    }

    public void setAllowedEndTime(LocalTime allowedEndTime) {
        this.allowedEndTime = allowedEndTime;
    }

    public Integer getGracePeriodMinutes() {
        return gracePeriodMinutes;
    }

    public void setGracePeriodMinutes(Integer gracePeriodMinutes) {
        this.gracePeriodMinutes = gracePeriodMinutes;
    }

    public Integer getBreakAllowanceMinutes() {
        return breakAllowanceMinutes;
    }

    public void setBreakAllowanceMinutes(Integer breakAllowanceMinutes) {
        this.breakAllowanceMinutes = breakAllowanceMinutes;
    }

    public Set<Integer> getWorkingDays() {
        return workingDays;
    }

    public void setWorkingDays(Set<Integer> workingDays) {
        this.workingDays = new LinkedHashSet<>(workingDays);
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public LocalDateTime getCreatedAtUtc() {
        return createdAtUtc;
    }

    public void setCreatedAtUtc(LocalDateTime createdAtUtc) {
        this.createdAtUtc = createdAtUtc;
    }

    public LocalDateTime getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    public void setUpdatedAtUtc(LocalDateTime updatedAtUtc) {
        this.updatedAtUtc = updatedAtUtc;
    }
}
