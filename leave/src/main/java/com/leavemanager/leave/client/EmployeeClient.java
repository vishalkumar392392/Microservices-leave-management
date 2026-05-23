package com.leavemanager.leave.client;

import com.leavemanager.leave.dto.ApiResponse;
import com.leavemanager.leave.dto.EmployeeResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.List;

@FeignClient(name = "employee-service", fallback = EmployeeClientFallback.class)
public interface EmployeeClient {

    @GetMapping("/api/employees/{id}")
    ApiResponse<EmployeeResponse> getEmployee(
            @PathVariable("id") String id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String userRole);

    @GetMapping("/api/employees/team/{managerId}")
    ApiResponse<List<EmployeeResponse>> getTeamMembers(
            @PathVariable("managerId") String managerId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String userRole);
}
