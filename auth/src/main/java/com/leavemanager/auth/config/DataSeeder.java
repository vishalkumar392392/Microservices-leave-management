package com.leavemanager.auth.config;

import com.leavemanager.auth.entity.User;
import com.leavemanager.auth.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class DataSeeder implements CommandLineRunner {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (userRepository.count() == 0) {
            String encodedPassword = passwordEncoder.encode("password123");

            createUser("e1a2b3c4-0001-0001-0001-000000000001", "alice@company.com",
                    encodedPassword, User.Role.MANAGER, "Alice Johnson");
            createUser("e1a2b3c4-0001-0001-0001-000000000002", "bob@company.com",
                    encodedPassword, User.Role.MANAGER, "Bob Williams");
            createUser("e1a2b3c4-0001-0001-0001-000000000003", "charlie@company.com",
                    encodedPassword, User.Role.EMPLOYEE, "Charlie Brown");
            createUser("e1a2b3c4-0001-0001-0001-000000000004", "diana@company.com",
                    encodedPassword, User.Role.EMPLOYEE, "Diana Prince");
            createUser("e1a2b3c4-0001-0001-0001-000000000005", "evan@company.com",
                    encodedPassword, User.Role.EMPLOYEE, "Evan Rogers");
        }
    }

    private void createUser(String id, String email, String password, User.Role role, String fullName) {
        User user = new User();
        user.setId(UUID.fromString(id));
        user.setEmail(email);
        user.setPassword(password);
        user.setRole(role);
        user.setFullName(fullName);
        user.setActive(true);
        userRepository.save(user);
    }
}
