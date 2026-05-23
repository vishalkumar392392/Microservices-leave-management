package com.leavemanager.employee.listener;

import com.leavemanager.employee.config.RabbitMQConfig;
import com.leavemanager.employee.dto.EmployeeCreatedEvent;
import com.leavemanager.employee.dto.UserRegisteredEvent;
import com.leavemanager.employee.entity.Employee;
import com.leavemanager.employee.repository.EmployeeRepository;
import com.leavemanager.employee.service.EmployeeEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Year;
import java.util.UUID;

@Component
public class UserRegisteredListener {

    private static final Logger log = LoggerFactory.getLogger(UserRegisteredListener.class);

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private EmployeeEventPublisher eventPublisher;

    @RabbitListener(queues = RabbitMQConfig.USER_REGISTERED_QUEUE)
    public void handleUserRegistered(UserRegisteredEvent event) {
        UUID userId = UUID.fromString(event.getUserId());

        if (employeeRepository.existsById(userId)) {
            log.warn("Employee already exists for userId={}, skipping creation", userId);
            return;
        }

        Employee emp = new Employee();
        emp.setId(userId);
        emp.setFullName(event.getFullName());
        emp.setEmail(event.getEmail());
        emp.setRole(Employee.Role.valueOf(event.getRole().toUpperCase()));
        emp.setDepartment(event.getDepartment() != null ? event.getDepartment() : "General");
        emp.setManagerId(event.getManagerId() != null ? UUID.fromString(event.getManagerId()) : null);
        emp.setJoiningDate(event.getJoiningDate() != null ? event.getJoiningDate() : LocalDate.now());
        emp.setActive(true);
        employeeRepository.save(emp);
        log.info("Created employee from signup: userId={}, email={}", userId, event.getEmail());

        EmployeeCreatedEvent createdEvent = new EmployeeCreatedEvent(
                emp.getId().toString(), emp.getEmail(), emp.getFullName(),
                emp.getJoiningDate(), Year.now().getValue());
        eventPublisher.publishEmployeeCreated(createdEvent);
    }
}
