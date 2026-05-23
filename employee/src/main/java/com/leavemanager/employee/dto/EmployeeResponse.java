package com.leavemanager.employee.dto;

import com.leavemanager.employee.entity.Employee;
import java.time.LocalDate;
import java.util.UUID;

public class EmployeeResponse {
    private UUID id;
    private String fullName;
    private String email;
    private String role;
    private String department;
    private UUID managerId;
    private LocalDate joiningDate;
    private boolean active;

    public static EmployeeResponse from(Employee e) {
        EmployeeResponse r = new EmployeeResponse();
        r.id = e.getId();
        r.fullName = e.getFullName();
        r.email = e.getEmail();
        r.role = e.getRole().name();
        r.department = e.getDepartment();
        r.managerId = e.getManagerId();
        r.joiningDate = e.getJoiningDate();
        r.active = e.isActive();
        return r;
    }

    public UUID getId() { return id; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public String getRole() { return role; }
    public String getDepartment() { return department; }
    public UUID getManagerId() { return managerId; }
    public LocalDate getJoiningDate() { return joiningDate; }
    public boolean isActive() { return active; }
}
