package com.likers.ams.workreport;

import com.likers.ams.auth.EmployeeAccount;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** One daily work report per employee per company-local date (Policy section 8). */
@Entity
@Table(name = "work_report")
public class WorkReport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @Column(name = "report_date", nullable = false)
    private LocalDate reportDate;

    @Column(name = "summary", length = 2000)
    private String summary;

    @Column(name = "blockers", length = 2000)
    private String blockers;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private WorkReportStatus status;

    @Column(name = "submitted_at_utc")
    private LocalDateTime submittedAtUtc;

    @Column(name = "created_at_utc", nullable = false)
    private LocalDateTime createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private LocalDateTime updatedAtUtc;

    @OneToMany(mappedBy = "workReport", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<WorkReportItem> items = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public EmployeeAccount getEmployee() { return employee; }
    public void setEmployee(EmployeeAccount employee) { this.employee = employee; }
    public LocalDate getReportDate() { return reportDate; }
    public void setReportDate(LocalDate reportDate) { this.reportDate = reportDate; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getBlockers() { return blockers; }
    public void setBlockers(String blockers) { this.blockers = blockers; }
    public WorkReportStatus getStatus() { return status; }
    public void setStatus(WorkReportStatus status) { this.status = status; }
    public LocalDateTime getSubmittedAtUtc() { return submittedAtUtc; }
    public void setSubmittedAtUtc(LocalDateTime submittedAtUtc) { this.submittedAtUtc = submittedAtUtc; }
    public LocalDateTime getCreatedAtUtc() { return createdAtUtc; }
    public void setCreatedAtUtc(LocalDateTime createdAtUtc) { this.createdAtUtc = createdAtUtc; }
    public LocalDateTime getUpdatedAtUtc() { return updatedAtUtc; }
    public void setUpdatedAtUtc(LocalDateTime updatedAtUtc) { this.updatedAtUtc = updatedAtUtc; }
    public List<WorkReportItem> getItems() { return items; }
    public void setItems(List<WorkReportItem> items) { this.items = items; }
}
