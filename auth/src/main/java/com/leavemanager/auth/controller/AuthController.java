package com.leavemanager.auth.controller;

import com.leavemanager.auth.dto.ApiResponse;
import com.leavemanager.auth.dto.LoginRequest;
import com.leavemanager.auth.dto.LoginResponse;
import com.leavemanager.auth.dto.SignupRequest;
import com.leavemanager.auth.entity.User;
import com.leavemanager.auth.service.AuthService;
import com.leavemanager.auth.service.JwtService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired
    private AuthService authService;

    @Autowired
    private JwtService jwtService;

    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<LoginResponse>> signup(@RequestBody SignupRequest request) {
        LoginResponse response = authService.signup(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Account created successfully", response));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(@RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success("Login successful", response));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<Object>> getCurrentUser(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        // Gateway skips JWT validation for /api/auth/**, so parse token directly if
        // X-User-Id absent
        if (userId == null && authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            userId = jwtService.extractUserId(token);
        }
        if (userId == null) {
            return ResponseEntity.status(401).body(ApiResponse.error("Unauthorized"));
        }
        User user = authService.getCurrentUser(userId);
        var userInfo = new java.util.HashMap<String, Object>();
        userInfo.put("id", user.getId().toString());
        userInfo.put("email", user.getEmail());
        userInfo.put("role", user.getRole().name());
        userInfo.put("fullName", user.getFullName());
        userInfo.put("active", user.isActive());
        return ResponseEntity.ok(ApiResponse.success("User retrieved", userInfo));
    }
}
