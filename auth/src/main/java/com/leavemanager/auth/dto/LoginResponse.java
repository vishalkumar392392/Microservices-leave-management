package com.leavemanager.auth.dto;

public class LoginResponse {
    private String token;
    private String userId;
    private String email;
    private String role;
    private String fullName;

    public LoginResponse(String token, String userId, String email, String role, String fullName) {
        this.token = token;
        this.userId = userId;
        this.email = email;
        this.role = role;
        this.fullName = fullName;
    }

    public String getToken() { return token; }
    public String getUserId() { return userId; }
    public String getEmail() { return email; }
    public String getRole() { return role; }
    public String getFullName() { return fullName; }
}
