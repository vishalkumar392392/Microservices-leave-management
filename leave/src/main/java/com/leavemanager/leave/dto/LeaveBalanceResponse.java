package com.leavemanager.leave.dto;

import com.leavemanager.leave.entity.LeaveBalance;

public class LeaveBalanceResponse {
    private String leaveType;
    private int year;
    private int totalDays;
    private int usedDays;
    private int pendingDays;
    private int availableDays;

    public static LeaveBalanceResponse from(LeaveBalance b) {
        LeaveBalanceResponse r = new LeaveBalanceResponse();
        r.leaveType = b.getLeaveType().name();
        r.year = b.getYear();
        r.totalDays = b.getTotalDays();
        r.usedDays = b.getUsedDays();
        r.pendingDays = b.getPendingDays();
        r.availableDays = b.getAvailableDays();
        return r;
    }

    public String getLeaveType() { return leaveType; }
    public int getYear() { return year; }
    public int getTotalDays() { return totalDays; }
    public int getUsedDays() { return usedDays; }
    public int getPendingDays() { return pendingDays; }
    public int getAvailableDays() { return availableDays; }
}
