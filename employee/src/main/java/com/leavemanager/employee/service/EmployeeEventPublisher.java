package com.leavemanager.employee.service;

import com.leavemanager.employee.config.RabbitMQConfig;
import com.leavemanager.employee.dto.EmployeeCreatedEvent;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class EmployeeEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(EmployeeEventPublisher.class);

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Retry(name = "rabbitmq-publish", fallbackMethod = "publishFallback")
    public void publishEmployeeCreated(EmployeeCreatedEvent event) {
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE, RabbitMQConfig.EMPLOYEE_CREATED_KEY, event);
        log.debug("Published EmployeeCreatedEvent for employeeId={}", event.getEmployeeId());
    }

    private void publishFallback(EmployeeCreatedEvent event, Throwable t) {
        log.error("Failed to publish EmployeeCreatedEvent after retries. employeeId={}, error={}",
                event.getEmployeeId(), t.getMessage());
        // Employee is already persisted — leave balances must be initialized manually via GET /balances
    }
}
