package com.leavemanager.auth.dto;

import java.time.LocalDate;

public class UserRegisteredEvent {
    private String userId;
    private String email;
    private String fullName;
    private String role;
    private String department;
    private String managerId;
    private LocalDate joiningDate;
    private int year;

    public UserRegisteredEvent() {}

    public UserRegisteredEvent(String userId, String email, String fullName, String role,
                                String department, String managerId, LocalDate joiningDate, int year) {
        this.userId = userId;
        this.email = email;
        this.fullName = fullName;
        this.role = role;
        this.department = department;
        this.managerId = managerId;
        this.joiningDate = joiningDate;
        this.year = year;
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getManagerId() { return managerId; }
    public void setManagerId(String managerId) { this.managerId = managerId; }
    public LocalDate getJoiningDate() { return joiningDate; }
    public void setJoiningDate(LocalDate joiningDate) { this.joiningDate = joiningDate; }
    public int getYear() { return year; }
    public void setYear(int year) { this.year = year; }
}
