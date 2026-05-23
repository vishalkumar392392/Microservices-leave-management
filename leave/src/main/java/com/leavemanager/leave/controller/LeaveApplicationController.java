package com.leavemanager.leave.controller;

import com.leavemanager.leave.dto.*;
import com.leavemanager.leave.service.LeaveApplicationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/leaves")
public class LeaveApplicationController {

    @Autowired
    private LeaveApplicationService leaveApplicationService;

    @PostMapping
    public ResponseEntity<ApiResponse<LeaveApplicationResponse>> applyLeave(
            @RequestBody LeaveApplicationRequest request,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        if (!"EMPLOYEE".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Only employees can apply for leave"));
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Leave application submitted", leaveApplicationService.applyLeave(userId, request)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<LeaveApplicationResponse>>> getMyLeaves(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        return ResponseEntity.ok(ApiResponse.success("Leave applications retrieved",
                leaveApplicationService.getMyLeaves(userId)));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<LeaveApplicationResponse>> getLeaveById(
            @PathVariable String id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        return ResponseEntity.ok(ApiResponse.success("Leave application retrieved",
                leaveApplicationService.getLeaveById(id, userId, role)));
    }

    @PutMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<LeaveApplicationResponse>> cancelLeave(
            @PathVariable String id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        if (!"EMPLOYEE".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Only employees can cancel leave"));
        }
        return ResponseEntity.ok(ApiResponse.success("Leave cancelled",
                leaveApplicationService.cancelLeave(id, userId)));
    }

    @PutMapping("/{id}/approve")
    public ResponseEntity<ApiResponse<LeaveApplicationResponse>> approveLeave(
            @PathVariable String id,
            @RequestBody ApprovalRequest approval,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Only managers can approve leave"));
        }
        return ResponseEntity.ok(ApiResponse.success("Leave approved",
                leaveApplicationService.approveLeave(id, approval, userId)));
    }

    @PutMapping("/{id}/reject")
    public ResponseEntity<ApiResponse<LeaveApplicationResponse>> rejectLeave(
            @PathVariable String id,
            @RequestBody ApprovalRequest approval,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Only managers can reject leave"));
        }
        return ResponseEntity.ok(ApiResponse.success("Leave rejected",
                leaveApplicationService.rejectLeave(id, approval, userId)));
    }

    @GetMapping("/team")
    public ResponseEntity<ApiResponse<List<LeaveApplicationResponse>>> getTeamPendingLeaves(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Access denied"));
        }
        return ResponseEntity.ok(ApiResponse.success("Team pending leaves retrieved",
                leaveApplicationService.getTeamPendingLeaves(userId)));
    }
}
