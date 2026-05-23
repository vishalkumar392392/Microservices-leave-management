package com.leavemanager.auth.service;

import com.leavemanager.auth.config.RabbitMQConfig;
import com.leavemanager.auth.dto.LoginRequest;
import com.leavemanager.auth.dto.LoginResponse;
import com.leavemanager.auth.dto.SignupRequest;
import com.leavemanager.auth.dto.UserRegisteredEvent;
import com.leavemanager.auth.entity.User;
import com.leavemanager.auth.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Year;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        if (!user.isActive()) {
            throw new BadCredentialsException("Account is inactive");
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new BadCredentialsException("Invalid email or password");
        }

        String token = jwtService.generateToken(user);
        return new LoginResponse(token, user.getId().toString(), user.getEmail(),
                user.getRole().name(), user.getFullName());
    }

    public LoginResponse signup(SignupRequest request) {
        if (userRepository.findByEmail(request.getEmail()).isPresent()) {
            throw new IllegalArgumentException("Email already registered: " + request.getEmail());
        }
        if (request.getFullName() == null || request.getFullName().isBlank()) {
            throw new IllegalArgumentException("Full name is required");
        }
        if (request.getPassword() == null || request.getPassword().length() < 6) {
            throw new IllegalArgumentException("Password must be at least 6 characters");
        }

        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setFullName(request.getFullName());
        user.setRole(User.Role.valueOf(
                request.getRole() != null ? request.getRole().toUpperCase() : "EMPLOYEE"));
        user.setActive(true);
        userRepository.save(user);

        UserRegisteredEvent event = new UserRegisteredEvent(
                user.getId().toString(),
                user.getEmail(),
                user.getFullName(),
                user.getRole().name(),
                request.getDepartment() != null ? request.getDepartment() : "General",
                request.getManagerId(),
                LocalDate.now(),
                Year.now().getValue());
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE, RabbitMQConfig.USER_REGISTERED_KEY, event);
            log.info("Published UserRegisteredEvent for userId={}", user.getId());
        } catch (Exception e) {
            log.warn("Could not publish UserRegisteredEvent for {}: {}", user.getEmail(), e.getMessage());
        }

        String token = jwtService.generateToken(user);
        return new LoginResponse(token, user.getId().toString(), user.getEmail(),
                user.getRole().name(), user.getFullName());
    }

    public User getCurrentUser(String userId) {
        return userRepository.findById(java.util.UUID.fromString(userId))
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("User not found"));
    }
}
