package com.leavemanager.employee.config;

import com.leavemanager.employee.dto.EmployeeCreatedEvent;
import com.leavemanager.employee.entity.Employee;
import com.leavemanager.employee.repository.EmployeeRepository;
import com.leavemanager.employee.service.EmployeeEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.Year;
import java.util.UUID;

@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    @Autowired
    private EmployeeRepository employeeRepository;

    @Autowired
    private EmployeeEventPublisher eventPublisher;

    @Override
    public void run(String... args) {
        if (employeeRepository.count() == 0) {
            UUID aliceId = UUID.fromString("e1a2b3c4-0001-0001-0001-000000000001");
            UUID bobId   = UUID.fromString("e1a2b3c4-0001-0001-0001-000000000002");
            UUID charlieId = UUID.fromString("e1a2b3c4-0001-0001-0001-000000000003");
            UUID dianaId   = UUID.fromString("e1a2b3c4-0001-0001-0001-000000000004");
            UUID evanId    = UUID.fromString("e1a2b3c4-0001-0001-0001-000000000005");

            Employee alice = createEmployee(aliceId, "Alice Johnson", "alice@company.com",
                    Employee.Role.MANAGER, "Engineering", null, LocalDate.of(2020, 1, 1));
            Employee bob = createEmployee(bobId, "Bob Williams", "bob@company.com",
                    Employee.Role.MANAGER, "Operations", null, LocalDate.of(2020, 1, 1));
            createEmployee(charlieId, "Charlie Brown", "charlie@company.com",
                    Employee.Role.EMPLOYEE, "Engineering", aliceId, LocalDate.of(2021, 3, 15));
            createEmployee(dianaId, "Diana Prince", "diana@company.com",
                    Employee.Role.EMPLOYEE, "Engineering", aliceId, LocalDate.of(2021, 6, 1));
            createEmployee(evanId, "Evan Rogers", "evan@company.com",
                    Employee.Role.EMPLOYEE, "Operations", bobId, LocalDate.of(2022, 1, 10));

            // Publish events to initialize leave balances
            publishEvent(aliceId, "alice@company.com", "Alice Johnson", LocalDate.of(2020, 1, 1));
            publishEvent(bobId, "bob@company.com", "Bob Williams", LocalDate.of(2020, 1, 1));
            publishEvent(charlieId, "charlie@company.com", "Charlie Brown", LocalDate.of(2021, 3, 15));
            publishEvent(dianaId, "diana@company.com", "Diana Prince", LocalDate.of(2021, 6, 1));
            publishEvent(evanId, "evan@company.com", "Evan Rogers", LocalDate.of(2022, 1, 10));

            log.info("Employee seed data loaded");
        }
    }

    private Employee createEmployee(UUID id, String fullName, String email, Employee.Role role,
                                     String department, UUID managerId, LocalDate joiningDate) {
        Employee emp = new Employee();
        emp.setId(id);
        emp.setFullName(fullName);
        emp.setEmail(email);
        emp.setRole(role);
        emp.setDepartment(department);
        emp.setManagerId(managerId);
        emp.setJoiningDate(joiningDate);
        emp.setActive(true);
        return employeeRepository.save(emp);
    }

    private void publishEvent(UUID id, String email, String fullName, LocalDate joiningDate) {
        EmployeeCreatedEvent event = new EmployeeCreatedEvent(
                id.toString(), email, fullName, joiningDate, Year.now().getValue());
        eventPublisher.publishEmployeeCreated(event);
    }
}
