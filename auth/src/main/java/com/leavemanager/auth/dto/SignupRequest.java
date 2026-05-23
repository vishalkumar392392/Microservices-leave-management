package com.leavemanager.auth.dto;

public class SignupRequest {
    private String email;
    private String password;
    private String fullName;
    private String role;       // EMPLOYEE | MANAGER
    private String department;
    private String managerId;  // UUID string, required for EMPLOYEE role

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getManagerId() { return managerId; }
    public void setManagerId(String managerId) { this.managerId = managerId; }
}
