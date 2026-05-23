package com.leavemanager.leave.listener;

import com.leavemanager.leave.config.RabbitMQConfig;
import com.leavemanager.leave.dto.EmployeeCreatedEvent;
import com.leavemanager.leave.service.LeaveBalanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class EmployeeEventListener {

    private static final Logger log = LoggerFactory.getLogger(EmployeeEventListener.class);

    @Autowired
    private LeaveBalanceService leaveBalanceService;

    @RabbitListener(queues = RabbitMQConfig.EMPLOYEE_CREATED_QUEUE)
    public void onEmployeeCreated(EmployeeCreatedEvent event) {
        log.info("Received EmployeeCreatedEvent for employee: {}", event.getEmployeeId());
        try {
            leaveBalanceService.initializeBalances(
                    UUID.fromString(event.getEmployeeId()), event.getYear());
            log.info("Leave balances initialized for employee: {}", event.getEmployeeId());
        } catch (Exception e) {
            log.error("Failed to initialize leave balances for employee {}: {}",
                    event.getEmployeeId(), e.getMessage());
            throw e;
        }
    }
}
