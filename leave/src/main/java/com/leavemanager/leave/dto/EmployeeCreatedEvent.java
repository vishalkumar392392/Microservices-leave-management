package com.leavemanager.leave.dto;

import java.io.Serializable;
import java.time.LocalDate;

public class EmployeeCreatedEvent implements Serializable {
    private String employeeId;
    private String email;
    private String fullName;
    private LocalDate joiningDate;
    private int year;

    public String getEmployeeId() { return employeeId; }
    public void setEmployeeId(String employeeId) { this.employeeId = employeeId; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public LocalDate getJoiningDate() { return joiningDate; }
    public void setJoiningDate(LocalDate joiningDate) { this.joiningDate = joiningDate; }
    public int getYear() { return year; }
    public void setYear(int year) { this.year = year; }
}
