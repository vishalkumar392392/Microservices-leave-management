package com.leavemanager.notification.controller;

import com.leavemanager.notification.dto.ApiResponse;
import com.leavemanager.notification.entity.NotificationLog;
import com.leavemanager.notification.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    @Autowired
    private NotificationService notificationService;

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<List<NotificationLog>>> getMyNotifications(
            @RequestHeader("X-User-Id") String userId) {
        return ResponseEntity.ok(ApiResponse.success("Notifications retrieved",
                notificationService.getMyNotifications(userId)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<NotificationLog>>> getAllNotifications(
            @RequestHeader("X-User-Role") String role,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Access denied"));
        }
        return ResponseEntity.ok(ApiResponse.success("All notifications retrieved",
                notificationService.getAllNotifications(page, size)));
    }

    @GetMapping("/employee/{id}")
    public ResponseEntity<ApiResponse<List<NotificationLog>>> getEmployeeNotifications(
            @PathVariable String id,
            @RequestHeader("X-User-Role") String role) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Access denied"));
        }
        return ResponseEntity.ok(ApiResponse.success("Employee notifications retrieved",
                notificationService.getEmployeeNotifications(id)));
    }
}
