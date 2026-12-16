package com.likers.ams.workreport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "work_report_item")
public class WorkReportItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "report_id", nullable = false)
    private WorkReport workReport;

    @Column(name = "task_description", nullable = false, length = 1000)
    private String taskDescription;

    @Column(name = "project_name", length = 160)
    private String projectName;

    @Column(name = "minutes_spent", nullable = false)
    private int minutesSpent;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public WorkReport getWorkReport() { return workReport; }
    public void setWorkReport(WorkReport workReport) { this.workReport = workReport; }
    public String getTaskDescription() { return taskDescription; }
    public void setTaskDescription(String taskDescription) { this.taskDescription = taskDescription; }
    public String getProjectName() { return projectName; }
    public void setProjectName(String projectName) { this.projectName = projectName; }
    public int getMinutesSpent() { return minutesSpent; }
    public void setMinutesSpent(int minutesSpent) { this.minutesSpent = minutesSpent; }
}
