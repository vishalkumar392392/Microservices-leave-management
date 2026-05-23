package com.leavemanager.leave.controller;

import com.leavemanager.leave.dto.ApiResponse;
import com.leavemanager.leave.dto.LeaveBalanceResponse;
import com.leavemanager.leave.service.LeaveBalanceService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/leaves/balances")
public class LeaveBalanceController {

    @Autowired
    private LeaveBalanceService leaveBalanceService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<LeaveBalanceResponse>>> getMyBalances(
            @RequestHeader("X-User-Id") String userId) {
        return ResponseEntity.ok(ApiResponse.success("Balances retrieved",
                leaveBalanceService.getBalances(UUID.fromString(userId))));
    }

    @GetMapping("/{employeeId}")
    public ResponseEntity<ApiResponse<List<LeaveBalanceResponse>>> getEmployeeBalances(
            @PathVariable String employeeId,
            @RequestHeader("X-User-Role") String role) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Access denied"));
        }
        return ResponseEntity.ok(ApiResponse.success("Balances retrieved",
                leaveBalanceService.getBalances(UUID.fromString(employeeId))));
    }
}
