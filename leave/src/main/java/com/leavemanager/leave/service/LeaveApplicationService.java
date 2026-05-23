package com.leavemanager.leave.service;

import com.leavemanager.leave.client.EmployeeClient;
import com.leavemanager.leave.config.RabbitMQConfig;
import com.leavemanager.leave.dto.*;
import com.leavemanager.leave.entity.*;
import com.leavemanager.leave.repository.LeaveApplicationRepository;
import com.leavemanager.leave.repository.LeaveBalanceRepository;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class LeaveApplicationService {

    private static final Logger log = LoggerFactory.getLogger(LeaveApplicationService.class);

    @Autowired
    private LeaveApplicationRepository leaveApplicationRepository;

    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;

    @Autowired
    private LeaveBalanceService leaveBalanceService;

    @Autowired
    private LeaveValidationService validationService;

    @Autowired
    private EmployeeClient employeeClient;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Transactional
    public LeaveApplicationResponse applyLeave(String employeeId, LeaveApplicationRequest request) {
        UUID empId = UUID.fromString(employeeId);
        LeaveType leaveType = LeaveType.valueOf(request.getLeaveType().toUpperCase());

        LeaveBalance balance = leaveBalanceService.getBalance(empId, leaveType);
        int days = validationService.countWeekdays(request.getStartDate(), request.getEndDate());

        validationService.validate(empId, request.getStartDate(), request.getEndDate(), days, balance);

        LeaveApplication application = new LeaveApplication();
        application.setEmployeeId(empId);
        application.setLeaveType(leaveType);
        application.setStartDate(request.getStartDate());
        application.setEndDate(request.getEndDate());
        application.setNumberOfDays(days);
        application.setReason(request.getReason());
        application.setStatus(LeaveStatus.PENDING);
        LeaveApplication saved = leaveApplicationRepository.save(application);

        balance.setPendingDays(balance.getPendingDays() + days);
        leaveBalanceRepository.save(balance);

        publishNotification(employeeId, "Leave Application Submitted",
                "Your " + leaveType.name() + " leave from " + request.getStartDate() +
                " to " + request.getEndDate() + " has been submitted and is pending approval.",
                "LEAVE_APPLIED");

        return LeaveApplicationResponse.from(saved);
    }

    @Bulkhead(name = "leave-read", type = Bulkhead.Type.SEMAPHORE)
    public List<LeaveApplicationResponse> getMyLeaves(String employeeId) {
        return leaveApplicationRepository.findByEmployeeId(UUID.fromString(employeeId))
                .stream().map(LeaveApplicationResponse::from).collect(Collectors.toList());
    }

    public LeaveApplicationResponse getLeaveById(String id, String userId, String role) {
        LeaveApplication app = leaveApplicationRepository.findById(UUID.fromString(id))
                .orElseThrow(() -> new EntityNotFoundException("Leave application not found: " + id));
        if (!"MANAGER".equals(role) && !app.getEmployeeId().toString().equals(userId)) {
            throw new SecurityException("Access denied");
        }
        return LeaveApplicationResponse.from(app);
    }

    @Transactional
    public LeaveApplicationResponse cancelLeave(String id, String employeeId) {
        LeaveApplication app = leaveApplicationRepository.findById(UUID.fromString(id))
                .orElseThrow(() -> new EntityNotFoundException("Leave application not found: " + id));
        if (!app.getEmployeeId().toString().equals(employeeId)) {
            throw new SecurityException("Access denied");
        }
        if (app.getStatus() != LeaveStatus.PENDING) {
            throw new IllegalStateException("Only PENDING applications can be cancelled");
        }

        app.setStatus(LeaveStatus.CANCELLED);
        app.setActionTakenAt(LocalDateTime.now());
        leaveApplicationRepository.save(app);

        LeaveBalance balance = leaveBalanceService.getBalance(app.getEmployeeId(), app.getLeaveType());
        balance.setPendingDays(balance.getPendingDays() - app.getNumberOfDays());
        leaveBalanceRepository.save(balance);

        publishNotification(employeeId, "Leave Application Cancelled",
                "Your leave application for " + app.getStartDate() + " to " + app.getEndDate() +
                " has been cancelled.", "LEAVE_CANCELLED");

        return LeaveApplicationResponse.from(app);
    }

    @CircuitBreaker(name = "employee-service", fallbackMethod = "approveLeaveServiceUnavailable")
    @Transactional
    public LeaveApplicationResponse approveLeave(String id, ApprovalRequest approval, String managerId) {
        LeaveApplication app = leaveApplicationRepository.findById(UUID.fromString(id))
                .orElseThrow(() -> new EntityNotFoundException("Leave application not found: " + id));
        if (app.getStatus() != LeaveStatus.PENDING) {
            throw new IllegalStateException("Only PENDING applications can be approved");
        }

        ApiResponse<EmployeeResponse> empResponse = employeeClient.getEmployee(
                app.getEmployeeId().toString(), managerId, "MANAGER");
        if (empResponse == null || empResponse.getData() == null) {
            throw new RuntimeException("Employee service unavailable. Cannot verify manager relationship.");
        }
        EmployeeResponse employee = empResponse.getData();
        if (employee.getManagerId() == null || !employee.getManagerId().toString().equals(managerId)) {
            throw new SecurityException("You are not the manager of this employee");
        }

        app.setStatus(LeaveStatus.APPROVED);
        app.setManagerId(UUID.fromString(managerId));
        app.setManagerComment(approval.getComment());
        app.setActionTakenAt(LocalDateTime.now());
        leaveApplicationRepository.save(app);

        LeaveBalance balance = leaveBalanceService.getBalance(app.getEmployeeId(), app.getLeaveType());
        balance.setUsedDays(balance.getUsedDays() + app.getNumberOfDays());
        balance.setPendingDays(balance.getPendingDays() - app.getNumberOfDays());
        leaveBalanceRepository.save(balance);

        publishNotification(app.getEmployeeId().toString(), "Leave Approved",
                "Your " + app.getLeaveType().name() + " leave from " + app.getStartDate() +
                " to " + app.getEndDate() + " has been approved. Comment: " + approval.getComment(),
                "LEAVE_APPROVED");

        return LeaveApplicationResponse.from(app);
    }

    @CircuitBreaker(name = "employee-service", fallbackMethod = "rejectLeaveServiceUnavailable")
    @Transactional
    public LeaveApplicationResponse rejectLeave(String id, ApprovalRequest approval, String managerId) {
        LeaveApplication app = leaveApplicationRepository.findById(UUID.fromString(id))
                .orElseThrow(() -> new EntityNotFoundException("Leave application not found: " + id));
        if (app.getStatus() != LeaveStatus.PENDING) {
            throw new IllegalStateException("Only PENDING applications can be rejected");
        }

        ApiResponse<EmployeeResponse> empResponse = employeeClient.getEmployee(
                app.getEmployeeId().toString(), managerId, "MANAGER");
        if (empResponse == null || empResponse.getData() == null) {
            throw new RuntimeException("Employee service unavailable. Cannot verify manager relationship.");
        }
        EmployeeResponse employee = empResponse.getData();
        if (employee.getManagerId() == null || !employee.getManagerId().toString().equals(managerId)) {
            throw new SecurityException("You are not the manager of this employee");
        }

        app.setStatus(LeaveStatus.REJECTED);
        app.setManagerId(UUID.fromString(managerId));
        app.setManagerComment(approval.getComment());
        app.setActionTakenAt(LocalDateTime.now());
        leaveApplicationRepository.save(app);

        LeaveBalance balance = leaveBalanceService.getBalance(app.getEmployeeId(), app.getLeaveType());
        balance.setPendingDays(balance.getPendingDays() - app.getNumberOfDays());
        leaveBalanceRepository.save(balance);

        publishNotification(app.getEmployeeId().toString(), "Leave Rejected",
                "Your " + app.getLeaveType().name() + " leave from " + app.getStartDate() +
                " to " + app.getEndDate() + " has been rejected. Reason: " + approval.getComment(),
                "LEAVE_REJECTED");

        return LeaveApplicationResponse.from(app);
    }

    @CircuitBreaker(name = "employee-service", fallbackMethod = "getTeamPendingLeavesFallback")
    @Bulkhead(name = "leave-read", type = Bulkhead.Type.SEMAPHORE)
    public List<LeaveApplicationResponse> getTeamPendingLeaves(String managerId) {
        ApiResponse<List<EmployeeResponse>> teamResponse = employeeClient.getTeamMembers(managerId, managerId, "MANAGER");
        if (teamResponse == null || teamResponse.getData() == null) {
            return Collections.emptyList();
        }
        List<UUID> teamIds = teamResponse.getData().stream()
                .map(e -> e.getId())
                .collect(Collectors.toList());
        if (teamIds.isEmpty()) {
            return Collections.emptyList();
        }
        return leaveApplicationRepository.findByEmployeeIdInAndStatus(teamIds, LeaveStatus.PENDING)
                .stream().map(LeaveApplicationResponse::from).collect(Collectors.toList());
    }

    // --- Circuit Breaker fallback methods ---
    // Re-throw business exceptions (SecurityException, EntityNotFoundException, etc.) as-is.
    // Only swallow infrastructure failures (Feign down, CB open, timeout).

    private LeaveApplicationResponse approveLeaveServiceUnavailable(String id, ApprovalRequest approval, String managerId, Throwable t) {
        if (t instanceof SecurityException se) throw se;
        if (t instanceof EntityNotFoundException nfe) throw nfe;
        if (t instanceof IllegalStateException ise) throw ise;
        log.warn("CircuitBreaker: Employee service unavailable during approveLeave. id={}, error={}", id, t.getMessage());
        throw new RuntimeException("Employee Service is currently unavailable. Cannot verify manager relationship. Please try again later.");
    }

    private LeaveApplicationResponse rejectLeaveServiceUnavailable(String id, ApprovalRequest approval, String managerId, Throwable t) {
        if (t instanceof SecurityException se) throw se;
        if (t instanceof EntityNotFoundException nfe) throw nfe;
        if (t instanceof IllegalStateException ise) throw ise;
        log.warn("CircuitBreaker: Employee service unavailable during rejectLeave. id={}, error={}", id, t.getMessage());
        throw new RuntimeException("Employee Service is currently unavailable. Cannot verify manager relationship. Please try again later.");
    }

    private List<LeaveApplicationResponse> getTeamPendingLeavesFallback(String managerId, Throwable t) {
        if (t instanceof SecurityException se) throw se;
        log.warn("CircuitBreaker: Employee service unavailable for team pending leaves. managerId={}, error={}", managerId, t.getMessage());
        return Collections.emptyList();
    }

    private void publishNotification(String recipientId, String subject, String message, String type) {
        try {
            NotificationEvent event = new NotificationEvent(recipientId, "", subject, message, type);
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE, RabbitMQConfig.NOTIFICATION_KEY, event);
        } catch (Exception e) {
            // Log but don't fail the main operation
        }
    }
}
