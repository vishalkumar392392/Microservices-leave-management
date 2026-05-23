package com.leavemanager.leave.dto;

import com.leavemanager.leave.entity.LeaveApplication;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public class LeaveApplicationResponse {
    private UUID id;
    private UUID employeeId;
    private String leaveType;
    private LocalDate startDate;
    private LocalDate endDate;
    private int numberOfDays;
    private String reason;
    private String status;
    private UUID managerId;
    private String managerComment;
    private LocalDateTime appliedAt;
    private LocalDateTime actionTakenAt;

    public static LeaveApplicationResponse from(LeaveApplication app) {
        LeaveApplicationResponse r = new LeaveApplicationResponse();
        r.id = app.getId();
        r.employeeId = app.getEmployeeId();
        r.leaveType = app.getLeaveType().name();
        r.startDate = app.getStartDate();
        r.endDate = app.getEndDate();
        r.numberOfDays = app.getNumberOfDays();
        r.reason = app.getReason();
        r.status = app.getStatus().name();
        r.managerId = app.getManagerId();
        r.managerComment = app.getManagerComment();
        r.appliedAt = app.getAppliedAt();
        r.actionTakenAt = app.getActionTakenAt();
        return r;
    }

    public UUID getId() { return id; }
    public UUID getEmployeeId() { return employeeId; }
    public String getLeaveType() { return leaveType; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public int getNumberOfDays() { return numberOfDays; }
    public String getReason() { return reason; }
    public String getStatus() { return status; }
    public UUID getManagerId() { return managerId; }
    public String getManagerComment() { return managerComment; }
    public LocalDateTime getAppliedAt() { return appliedAt; }
    public LocalDateTime getActionTakenAt() { return actionTakenAt; }
}
