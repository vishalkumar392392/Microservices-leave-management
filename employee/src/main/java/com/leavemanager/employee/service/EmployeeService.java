package com.leavemanager.employee.service;

import com.leavemanager.employee.config.RabbitMQConfig;
import com.leavemanager.employee.dto.EmployeeCreatedEvent;
import com.leavemanager.employee.dto.EmployeeRequest;
import com.leavemanager.employee.dto.EmployeeResponse;
import com.leavemanager.employee.entity.Employee;
import com.leavemanager.employee.repository.EmployeeRepository;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.retry.annotation.Retry;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class EmployeeService {

    private static final Logger log = LoggerFactory.getLogger(EmployeeService.class);

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private EmployeeEventPublisher eventPublisher;

    @Bulkhead(name = "employee-read", type = Bulkhead.Type.SEMAPHORE)
    public Page<EmployeeResponse> getAllEmployees(int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending());
        return employeeRepository.findAll(pageable).map(EmployeeResponse::from);
    }

    public EmployeeResponse getEmployeeById(String id) {
        Employee emp = employeeRepository.findById(UUID.fromString(id))
                .orElseThrow(() -> new EntityNotFoundException("Employee not found: " + id));
        return EmployeeResponse.from(emp);
    }

    public EmployeeResponse getMyProfile(String userId) {
        return getEmployeeById(userId);
    }

    @Bulkhead(name = "employee-read", type = Bulkhead.Type.SEMAPHORE)
    public List<EmployeeResponse> getTeamMembers(String managerId) {
        return employeeRepository.findByManagerId(UUID.fromString(managerId))
                .stream().map(EmployeeResponse::from).collect(Collectors.toList());
    }

    public EmployeeResponse createEmployee(EmployeeRequest request) {
        Employee emp = new Employee();
        emp.setId(UUID.randomUUID());
        emp.setFullName(request.getFullName());
        emp.setEmail(request.getEmail());
        emp.setRole(Employee.Role.valueOf(request.getRole().toUpperCase()));
        emp.setDepartment(request.getDepartment());
        emp.setManagerId(request.getManagerId() != null ? UUID.fromString(request.getManagerId()) : null);
        emp.setJoiningDate(request.getJoiningDate() != null ? request.getJoiningDate() : LocalDate.now());
        emp.setActive(true);
        Employee saved = employeeRepository.save(emp);

        EmployeeCreatedEvent event = new EmployeeCreatedEvent(
                saved.getId().toString(), saved.getEmail(), saved.getFullName(),
                saved.getJoiningDate(), Year.now().getValue());
        eventPublisher.publishEmployeeCreated(event);

        return EmployeeResponse.from(saved);
    }

    public EmployeeResponse updateEmployee(String id, EmployeeRequest request) {
        Employee emp = employeeRepository.findById(UUID.fromString(id))
                .orElseThrow(() -> new EntityNotFoundException("Employee not found: " + id));
        if (request.getFullName() != null) emp.setFullName(request.getFullName());
        if (request.getEmail() != null) emp.setEmail(request.getEmail());
        if (request.getRole() != null) emp.setRole(Employee.Role.valueOf(request.getRole().toUpperCase()));
        if (request.getDepartment() != null) emp.setDepartment(request.getDepartment());
        if (request.getManagerId() != null) emp.setManagerId(UUID.fromString(request.getManagerId()));
        if (request.getJoiningDate() != null) emp.setJoiningDate(request.getJoiningDate());
        return EmployeeResponse.from(employeeRepository.save(emp));
    }
}
