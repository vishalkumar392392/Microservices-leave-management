package com.leavemanager.leave.client;

import com.leavemanager.leave.dto.ApiResponse;
import com.leavemanager.leave.dto.EmployeeResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class EmployeeClientFallback implements EmployeeClient {

    private static final Logger log = LoggerFactory.getLogger(EmployeeClientFallback.class);

    @Override
    public ApiResponse<EmployeeResponse> getEmployee(String id, String userId, String userRole) {
        log.warn("Employee service circuit breaker triggered for employee id: {}", id);
        return null;
    }

    @Override
    public ApiResponse<List<EmployeeResponse>> getTeamMembers(String managerId, String userId, String userRole) {
        log.warn("Employee service circuit breaker triggered for getTeamMembers, managerId: {}", managerId);
        return null;
    }
}
