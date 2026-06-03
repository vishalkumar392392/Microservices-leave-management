# Employee Leave Management System — Architecture & Implementation Plan

## Overview

A backend microservices system for an Employee Leave Management Portal built with **Java Spring Boot**, **H2 in-memory database**, and **4 core microservices**.

---

## System Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                    Docker Network: lms-network                  │
│                                                                  │
│  Client ──► :8080 API Gateway                                   │
│                │  (JWT filter, routing, circuit breaker)        │
│                │                                                 │
│       ┌────────┼──────────────────────────┐                     │
│       ▼        ▼           ▼              ▼                     │
│     :8081    :8082        :8083          :8084                   │
│     Auth   Employee      Leave       Notification               │
│     Svc      Svc          Svc           Svc                     │
│                │            │              ▲                     │
│                └────────────┴──────────────┘                    │
│                  Async: RabbitMQ (:5672)                        │
│                  Sync:  OpenFeign (Leave → Employee)            │
│                  Registry: Eureka (:8761)                       │
└─────────────────────────────────────────────────────────────────┘
```

**7 containers total**: `eureka-server`, `api-gateway`, `auth-service`, `employee-service`, `leave-service`, `notification-service`, `rabbitmq`

---

## Technology Stack

| Layer | Technology |
|-------|-----------|
| Language | Java 17 |
| Framework | Spring Boot 3.2.5 |
| Cloud | Spring Cloud 2023.0.1 |
| API Gateway | Spring Cloud Gateway (WebFlux) |
| Service Discovery | Netflix Eureka |
| Auth | Spring Security + JJWT 0.11.5 |
| Inter-service (sync) | OpenFeign + Resilience4j Circuit Breaker |
| Inter-service (async) | Spring AMQP + RabbitMQ |
| Database | H2 in-memory + Spring Data JPA |
| Tracing | Micrometer Tracing (Brave bridge) |
| Containerization | Docker + Docker Compose |

---

## Project Structure

```
leave-management-system/
├── pom.xml                          ← parent multi-module Maven POM
├── eureka-server/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── api-gateway/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── auth-service/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── employee-service/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── leave-service/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── notification-service/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── docker-compose.yml
└── postman/
    └── LeaveManagement.postman_collection.json
```

---

## Parent POM (pom.xml)

```xml
<groupId>com.lms</groupId>
<artifactId>leave-management-system</artifactId>
<version>1.0.0</version>
<packaging>pom</packaging>

<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>3.2.5</version>
</parent>

<properties>
  <java.version>17</java.version>
  <spring-cloud.version>2023.0.1</spring-cloud.version>
  <jjwt.version>0.11.5</jjwt.version>
</properties>

<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.springframework.cloud</groupId>
      <artifactId>spring-cloud-dependencies</artifactId>
      <version>${spring-cloud.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<modules>
  <module>eureka-server</module>
  <module>api-gateway</module>
  <module>auth-service</module>
  <module>employee-service</module>
  <module>leave-service</module>
  <module>notification-service</module>
</modules>
```

---

## Service-by-Service Breakdown

---

### 1. Eureka Server (Port 8761)

- Spring Cloud Eureka Server — no database
- All services register at `http://eureka-server:8761/eureka/`
- Dashboard: http://localhost:8761

#### Core Dependencies (pom.xml)

```xml
<!-- Service Registry -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-netflix-eureka-server</artifactId>
</dependency>

<!-- Health check endpoint -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Dev tools (hot reload) -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-devtools</artifactId>
  <scope>runtime</scope>
  <optional>true</optional>
</dependency>
```

#### application.properties

```properties
server.port=8761
spring.application.name=eureka-server

eureka.instance.hostname=eureka-server
eureka.client.register-with-eureka=false
eureka.client.fetch-registry=false
eureka.server.enable-self-preservation=false
eureka.server.wait-time-in-ms-when-sync-empty=0

management.endpoints.web.exposure.include=health,info
```

---

### 2. API Gateway (Port 8080)

> **Critical**: Gateway uses WebFlux (reactive). Do NOT add `spring-boot-starter-web` — only `spring-cloud-starter-gateway`.

#### Core Dependencies (pom.xml)

```xml
<!-- Gateway (includes WebFlux — do NOT add spring-boot-starter-web) -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-gateway</artifactId>
</dependency>

<!-- Eureka client for service discovery / load balancing -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-netflix-eureka-client</artifactId>
</dependency>

<!-- JWT parsing (validation only — no login here) -->
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-api</artifactId>
  <version>0.11.5</version>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-impl</artifactId>
  <version>0.11.5</version>
  <scope>runtime</scope>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-jackson</artifactId>
  <version>0.11.5</version>
  <scope>runtime</scope>
</dependency>

<!-- Distributed tracing -->
<dependency>
  <groupId>io.micrometer</groupId>
  <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>

<!-- Health check -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

#### application.properties

```properties
server.port=8080
spring.application.name=api-gateway

# Eureka
eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

# Enable discovery-based routing
spring.cloud.gateway.discovery.locator.enabled=true
spring.cloud.gateway.discovery.locator.lower-case-service-id=true

# Routes
spring.cloud.gateway.routes[0].id=auth-service
spring.cloud.gateway.routes[0].uri=lb://AUTH-SERVICE
spring.cloud.gateway.routes[0].predicates[0]=Path=/api/auth/**

spring.cloud.gateway.routes[1].id=employee-service
spring.cloud.gateway.routes[1].uri=lb://EMPLOYEE-SERVICE
spring.cloud.gateway.routes[1].predicates[0]=Path=/api/employees/**

spring.cloud.gateway.routes[2].id=leave-service
spring.cloud.gateway.routes[2].uri=lb://LEAVE-SERVICE
spring.cloud.gateway.routes[2].predicates[0]=Path=/api/leaves/**

spring.cloud.gateway.routes[3].id=notification-service
spring.cloud.gateway.routes[3].uri=lb://NOTIFICATION-SERVICE
spring.cloud.gateway.routes[3].predicates[0]=Path=/api/notifications/**

# JWT secret (must match auth-service)
jwt.secret=${JWT_SECRET:mySecretKey256BitsLongForHS256Algorithm!}

management.endpoints.web.exposure.include=health,info
```

#### Package structure

```
com.lms.gateway/
├── ApiGatewayApplication.java
├── filter/
│   └── JwtAuthenticationFilter.java   ← implements GlobalFilter
└── util/
    └── JwtUtil.java
```

#### JWT Filter Logic

1. Skip filter for `/api/auth/**`
2. Check `Authorization: Bearer <token>` header → 401 if missing
3. Validate HS256 signature + expiry using `jwt.secret`
4. On valid token → mutate request, inject headers downstream:
   - `X-User-Id: <userId>`
   - `X-User-Role: EMPLOYEE | MANAGER`
   - `X-User-Email: <email>`
5. On invalid/expired token → return `401 Unauthorized`

---

### 3. Auth Service (Port 8081)

#### Core Dependencies (pom.xml)

```xml
<!-- REST API -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-web</artifactId>
</dependency>

<!-- Spring Security (BCrypt password encoding) -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-security</artifactId>
</dependency>

<!-- JPA + H2 in-memory database -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
<dependency>
  <groupId>com.h2database</groupId>
  <artifactId>h2</artifactId>
  <scope>runtime</scope>
</dependency>

<!-- JWT generation -->
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-api</artifactId>
  <version>0.11.5</version>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-impl</artifactId>
  <version>0.11.5</version>
  <scope>runtime</scope>
</dependency>
<dependency>
  <groupId>io.jsonwebtoken</groupId>
  <artifactId>jjwt-jackson</artifactId>
  <version>0.11.5</version>
  <scope>runtime</scope>
</dependency>

<!-- Eureka client -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-netflix-eureka-client</artifactId>
</dependency>

<!-- Distributed tracing -->
<dependency>
  <groupId>io.micrometer</groupId>
  <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>

<!-- Health check -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Dev tools (hot reload) -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-devtools</artifactId>
  <scope>runtime</scope>
  <optional>true</optional>
</dependency>
```

#### application.properties

```properties
server.port=8081
spring.application.name=auth-service

# H2 in-memory database
spring.datasource.url=jdbc:h2:mem:authdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

# H2 console (useful for debugging)
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console

# JPA
spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop
spring.jpa.show-sql=false

# JWT
jwt.secret=${JWT_SECRET:mySecretKey256BitsLongForHS256Algorithm!}
jwt.expiration-ms=86400000

# Eureka
eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

management.endpoints.web.exposure.include=health,info
```

#### Package structure

```
com.lms.auth/
├── config/
│   ├── SecurityConfig.java
│   └── DataSeeder.java          ← CommandLineRunner, seeds users on startup
├── controller/
│   └── AuthController.java
├── dto/
│   ├── LoginRequest.java
│   ├── LoginResponse.java
│   └── ApiResponse.java
├── entity/
│   └── User.java
├── service/
│   ├── AuthService.java
│   └── JwtService.java
└── exception/
    └── GlobalExceptionHandler.java
```

#### User entity

```java
User { id(UUID), email, password(BCrypt), role(EMPLOYEE|MANAGER), fullName, active }
```

#### JWT token claims

```json
{
  "sub": "<userId UUID>",
  "role": "EMPLOYEE | MANAGER",
  "email": "user@company.com",
  "iat": 1234567890,
  "exp": 1234654290
}
```

#### REST Endpoints

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | /api/auth/login | None | Returns JWT token |
| GET | /api/auth/me | JWT | Returns current user info |

#### Pre-seeded users (fixed hardcoded UUIDs — same IDs used in Employee Service)

| UUID | Email | Role | Name |
|------|-------|------|------|
| `e1a2b3c4-0001-0001-0001-000000000001` | alice@company.com | MANAGER | Alice Johnson |
| `e1a2b3c4-0001-0001-0001-000000000002` | bob@company.com | MANAGER | Bob Williams |
| `e1a2b3c4-0001-0001-0001-000000000003` | charlie@company.com | EMPLOYEE | Charlie Brown |
| `e1a2b3c4-0001-0001-0001-000000000004` | diana@company.com | EMPLOYEE | Diana Prince |
| `e1a2b3c4-0001-0001-0001-000000000005` | evan@company.com | EMPLOYEE | Evan Rogers |

Password for all: `password123` (BCrypt-encoded at startup via `DataSeeder`)

---

### 4. Employee Service (Port 8082)

#### Core Dependencies (pom.xml)

```xml
<!-- REST API -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-web</artifactId>
</dependency>

<!-- JPA + H2 in-memory database -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
<dependency>
  <groupId>com.h2database</groupId>
  <artifactId>h2</artifactId>
  <scope>runtime</scope>
</dependency>

<!-- RabbitMQ — publishes EmployeeCreatedEvent -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>

<!-- Eureka client -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-netflix-eureka-client</artifactId>
</dependency>

<!-- Distributed tracing -->
<dependency>
  <groupId>io.micrometer</groupId>
  <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>

<!-- Health check -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Dev tools (hot reload) -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-devtools</artifactId>
  <scope>runtime</scope>
  <optional>true</optional>
</dependency>
```

#### application.properties

```properties
server.port=8082
spring.application.name=employee-service

# H2 in-memory database
spring.datasource.url=jdbc:h2:mem:employeedb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

spring.h2.console.enabled=true
spring.h2.console.path=/h2-console

spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop
spring.jpa.show-sql=false

# RabbitMQ
spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=5672
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}

# Eureka
eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

management.endpoints.web.exposure.include=health,info
```

#### Package structure

```
com.lms.employee/
├── config/
│   ├── RabbitMQConfig.java
│   └── DataSeeder.java
├── controller/
│   └── EmployeeController.java
├── dto/
│   ├── EmployeeRequest.java
│   ├── EmployeeResponse.java
│   └── EmployeeCreatedEvent.java   ← published to RabbitMQ
├── entity/
│   └── Employee.java
├── service/
│   └── EmployeeService.java
└── exception/
    └── GlobalExceptionHandler.java
```

#### Employee entity

```java
Employee {
  id(UUID),        // same UUID as Auth Service user
  fullName,
  email,
  role(EMPLOYEE|MANAGER),
  department,
  managerId,       // null for managers; references another Employee.id
  joiningDate,
  active
}
```

#### Pre-seeded employees (same UUIDs as Auth Service)

- Alice → MANAGER, managerId = null
- Bob → MANAGER, managerId = null
- Charlie → EMPLOYEE, managerId = Alice's UUID
- Diana → EMPLOYEE, managerId = Alice's UUID
- Evan → EMPLOYEE, managerId = Bob's UUID

#### REST Endpoints

| Method | Path | Role | Description |
|--------|------|------|-------------|
| GET | /api/employees | MANAGER | Get all employees (paginated) |
| GET | /api/employees/me | ANY | Get own profile |
| GET | /api/employees/{id} | EMPLOYEE(own)/MANAGER | Get by ID |
| POST | /api/employees | MANAGER | Create employee → publishes RabbitMQ event |
| PUT | /api/employees/{id} | MANAGER | Update employee |
| GET | /api/employees/team/{managerId} | MANAGER | Get team members |

**Role enforcement:** Controllers read `X-User-Id` and `X-User-Role` headers injected by the Gateway. No JWT library needed here.

---

### 5. Leave Service (Port 8083) — Most Complex

#### Core Dependencies (pom.xml)

```xml
<!-- REST API -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-web</artifactId>
</dependency>

<!-- JPA + H2 in-memory database -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
<dependency>
  <groupId>com.h2database</groupId>
  <artifactId>h2</artifactId>
  <scope>runtime</scope>
</dependency>

<!-- RabbitMQ — consumes EmployeeCreatedEvent, publishes NotificationEvent -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>

<!-- Feign — sync call to Employee Service -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-openfeign</artifactId>
</dependency>

<!-- Circuit Breaker (wraps Feign calls) -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-circuitbreaker-resilience4j</artifactId>
</dependency>

<!-- Eureka client -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-netflix-eureka-client</artifactId>
</dependency>

<!-- Distributed tracing -->
<dependency>
  <groupId>io.micrometer</groupId>
  <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>

<!-- Health check + circuit breaker metrics -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Dev tools (hot reload) -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-devtools</artifactId>
  <scope>runtime</scope>
  <optional>true</optional>
</dependency>
```

#### application.properties

```properties
server.port=8083
spring.application.name=leave-service

# H2 in-memory database
spring.datasource.url=jdbc:h2:mem:leavedb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

spring.h2.console.enabled=true
spring.h2.console.path=/h2-console

spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop
spring.jpa.show-sql=false

# RabbitMQ
spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=5672
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}
spring.rabbitmq.listener.simple.retry.enabled=true
spring.rabbitmq.listener.simple.retry.max-attempts=3

# Eureka
eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

# Feign + Circuit Breaker
spring.cloud.openfeign.circuitbreaker.enabled=true

resilience4j.circuitbreaker.instances.employee-service.sliding-window-size=5
resilience4j.circuitbreaker.instances.employee-service.failure-rate-threshold=50
resilience4j.circuitbreaker.instances.employee-service.wait-duration-in-open-state=10s
resilience4j.circuitbreaker.instances.employee-service.permitted-number-of-calls-in-half-open-state=3

resilience4j.timelimiter.instances.employee-service.timeout-duration=3s

management.endpoints.web.exposure.include=health,info,circuitbreakers
management.health.circuitbreakers.enabled=true
```

#### Package structure

```
com.lms.leave/
├── config/
│   ├── RabbitMQConfig.java
│   └── FeignConfig.java
├── controller/
│   ├── LeaveApplicationController.java
│   └── LeaveBalanceController.java
├── dto/
│   ├── LeaveApplicationRequest.java
│   ├── LeaveApplicationResponse.java
│   ├── LeaveBalanceResponse.java
│   ├── ApprovalRequest.java          ← approve/reject + comment
│   ├── LeaveFilterRequest.java       ← pagination + filters
│   ├── EmployeeCreatedEvent.java     ← consumed from RabbitMQ
│   └── NotificationEvent.java        ← published to RabbitMQ
├── entity/
│   ├── LeaveApplication.java
│   ├── LeaveBalance.java
│   ├── LeaveType.java                ← enum: CASUAL, SICK, PRIVILEGE
│   └── LeaveStatus.java              ← enum: PENDING, APPROVED, REJECTED, CANCELLED
├── service/
│   ├── LeaveApplicationService.java  ← @Transactional orchestrator
│   ├── LeaveBalanceService.java
│   └── LeaveValidationService.java   ← all business rules
├── client/
│   ├── EmployeeClient.java           ← Feign client
│   └── EmployeeClientFallback.java   ← Circuit breaker fallback
├── listener/
│   └── EmployeeEventListener.java    ← RabbitMQ consumer
└── exception/
    ├── GlobalExceptionHandler.java
    ├── InsufficientLeaveBalanceException.java
    └── LeaveOverlapException.java
```

#### Entities

```java
// Leave balance per employee, per type, per year
LeaveBalance {
  id(UUID), employeeId, leaveType, year,
  totalDays,    // CASUAL=12, SICK=10, PRIVILEGE=15
  usedDays,     // incremented on APPROVED
  pendingDays,  // incremented on PENDING, decremented on APPROVED/REJECTED
  @Version long version   // optimistic locking — prevents race conditions
  // availableDays = totalDays - usedDays - pendingDays (derived, not stored)
}

LeaveApplication {
  id(UUID), employeeId, leaveType,
  startDate, endDate, numberOfDays,
  reason, status, managerId,
  managerComment, appliedAt, actionTakenAt
}
```

#### Balance initialization (triggered by `EmployeeCreatedEvent` from RabbitMQ)

```
On event received → create 3 LeaveBalance rows for current year:
  CASUAL    → totalDays=12
  SICK      → totalDays=10
  PRIVILEGE → totalDays=15
```

#### Validation rules (`LeaveValidationService`)

1. `startDate >= today`
2. `endDate >= startDate`
3. `numberOfDays = count of weekdays (Mon–Fri) between start and end, must be >= 1`
4. `availableDays >= numberOfDays` → throw `InsufficientLeaveBalanceException`
5. No overlap: no existing PENDING/APPROVED application where date ranges intersect → throw `LeaveOverlapException`

#### Overlap detection query

```java
@Query("SELECT l FROM LeaveApplication l WHERE l.employeeId = :empId " +
       "AND l.status IN ('PENDING', 'APPROVED') " +
       "AND l.startDate <= :endDate AND l.endDate >= :startDate")
List<LeaveApplication> findOverlapping(...);
```

#### Apply / Approve / Reject flows

**Apply:**
1. Validate (all 5 rules)
2. Save `LeaveApplication` with `status=PENDING`
3. `pendingDays += numberOfDays`
4. Publish `NotificationEvent` to RabbitMQ (LEAVE_APPLIED)

**Approve:**
1. Verify application exists + `status=PENDING`
2. Feign call to Employee Service → verify `employee.managerId == X-User-Id`
3. Update: `status=APPROVED`, set `managerId`, `managerComment`, `actionTakenAt`
4. `usedDays += numberOfDays`, `pendingDays -= numberOfDays`
5. Publish `NotificationEvent` (LEAVE_APPROVED)

**Reject:**
1–2. Same as Approve
3. Update: `status=REJECTED`, set comment
4. `pendingDays -= numberOfDays` (balance fully restored)
5. Publish `NotificationEvent` (LEAVE_REJECTED)

#### Feign client with circuit breaker

```java
@FeignClient(name = "employee-service", fallback = EmployeeClientFallback.class)
public interface EmployeeClient {
    @GetMapping("/api/employees/{id}")
    EmployeeResponse getEmployee(@PathVariable String id,
                                 @RequestHeader("X-User-Id") String userId,
                                 @RequestHeader("X-User-Role") String userRole);
}

// If circuit is open → fallback returns null → service responds 503
// Approval is NEVER allowed without a verified manager relationship
```

#### Pagination / Filtering

- `LeaveFilterRequest { status, leaveType, fromDate, toDate, page, size, sortBy, sortDir }`
- Uses `Specification<LeaveApplication>` for dynamic JPA queries

#### REST Endpoints

| Method | Path | Role | Description |
|--------|------|------|-------------|
| POST | /api/leaves | EMPLOYEE | Apply for leave |
| GET | /api/leaves | EMPLOYEE/MANAGER | Leave history (paginated + filtered) |
| GET | /api/leaves/{id} | EMPLOYEE(own)/MANAGER | Get specific application |
| PUT | /api/leaves/{id}/cancel | EMPLOYEE | Cancel own PENDING application |
| PUT | /api/leaves/{id}/approve | MANAGER | Approve + comment |
| PUT | /api/leaves/{id}/reject | MANAGER | Reject + comment |
| GET | /api/leaves/team | MANAGER | All pending requests for manager's team |
| GET | /api/leaves/balances | EMPLOYEE | Own leave balances (current year) |
| GET | /api/leaves/balances/{employeeId} | MANAGER | Specific employee's leave balances |

---

### 6. Notification Service (Port 8084)

#### Core Dependencies (pom.xml)

```xml
<!-- REST API -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-web</artifactId>
</dependency>

<!-- JPA + H2 — stores notification logs -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
<dependency>
  <groupId>com.h2database</groupId>
  <artifactId>h2</artifactId>
  <scope>runtime</scope>
</dependency>

<!-- RabbitMQ — consumes NotificationEvent from notification.queue -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>

<!-- Eureka client -->
<dependency>
  <groupId>org.springframework.cloud</groupId>
  <artifactId>spring-cloud-starter-netflix-eureka-client</artifactId>
</dependency>

<!-- Distributed tracing -->
<dependency>
  <groupId>io.micrometer</groupId>
  <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>

<!-- Health check -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Dev tools (hot reload) -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-devtools</artifactId>
  <scope>runtime</scope>
  <optional>true</optional>
</dependency>
```

#### application.properties

```properties
server.port=8084
spring.application.name=notification-service

# H2 in-memory database
spring.datasource.url=jdbc:h2:mem:notificationdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

spring.h2.console.enabled=true
spring.h2.console.path=/h2-console

spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop
spring.jpa.show-sql=false

# RabbitMQ
spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=5672
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}
spring.rabbitmq.listener.simple.retry.enabled=true
spring.rabbitmq.listener.simple.retry.max-attempts=3

# Eureka
eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

management.endpoints.web.exposure.include=health,info
```

#### Package structure

```
com.lms.notification/
├── config/
│   └── RabbitMQConfig.java
├── controller/
│   └── NotificationController.java
├── dto/
│   └── NotificationEvent.java
├── entity/
│   └── NotificationLog.java
├── listener/
│   └── NotificationListener.java    ← @RabbitListener
└── service/
    └── NotificationService.java
```

#### NotificationEvent

```java
NotificationEvent {
  recipientId, recipientEmail, subject, message,
  type(LEAVE_APPLIED|LEAVE_APPROVED|LEAVE_REJECTED|LEAVE_CANCELLED),
  timestamp
}
```

#### NotificationLog entity

```java
NotificationLog { id(UUID), recipientId, recipientEmail, subject, message, type, receivedAt, processed }
```

**Listener behavior:** Log to SLF4J (`log.info(...)`) + save `NotificationLog` to H2.

#### REST Endpoints

| Method | Path | Role | Description |
|--------|------|------|-------------|
| GET | /api/notifications/me | EMPLOYEE | Own notification logs |
| GET | /api/notifications | MANAGER | All notification logs (paginated) |
| GET | /api/notifications/employee/{id} | MANAGER | Logs for specific employee |

---

## RabbitMQ Design

```
Exchange: lms.direct  (DirectExchange, durable=true)
   │
   ├── Routing Key: employee.created
   │       └── Queue: employee.created.queue  (durable=true)
   │               Consumer: Leave Service → EmployeeEventListener
   │
   └── Routing Key: notification.send
           └── Queue: notification.queue  (durable=true)
                   Consumer: Notification Service → NotificationListener
```

**Publishers:**
- Employee Service publishes `EmployeeCreatedEvent` → routing key `employee.created`
- Leave Service publishes `NotificationEvent` → routing key `notification.send`

**Shared `RabbitMQConfig` beans** (defined in every service that connects to RabbitMQ):
`DirectExchange`, `Queue`s, `Binding`s, `Jackson2JsonMessageConverter`, `RabbitTemplate`

---

## JWT Authentication Flow

```
1. POST /api/auth/login { email, password }
   → Auth Service validates credentials
   → Returns { token: "eyJ..." }

2. Client sends: Authorization: Bearer eyJ...

3. API Gateway JwtAuthenticationFilter:
   → Validates HS256 signature using jwt.secret
   → Checks expiry
   → Extracts claims

4. Gateway mutates request, injects headers:
   X-User-Id:    <userId UUID>
   X-User-Role:  EMPLOYEE | MANAGER
   X-User-Email: user@company.com

5. Downstream service reads headers directly — no JWT library needed
   Role checks performed in Controller/Service layer
```

---

## Cross-Cutting Concerns

| Concern | Implementation |
|---------|---------------|
| Authentication | JWT validated at Gateway only; `jwt.secret` in env var |
| Authorization | Role checks via `X-User-Role` header in each controller |
| Circuit Breaker | Resilience4j on Leave→Employee Feign client |
| Global Exceptions | `@RestControllerAdvice` per service; `ApiResponse<T>` wrapper |
| Logging | SLF4J + Logback; Notification Service logs all async events |
| Distributed Tracing | `micrometer-tracing-bridge-brave` in all services |
| Health Checks | Spring Actuator `/actuator/health` on all services |

**Standard `ApiResponse<T>` wrapper:**
```java
ApiResponse<T> { boolean success, String message, T data, LocalDateTime timestamp }
```

**Standard `GlobalExceptionHandler` handles:**
- `InsufficientLeaveBalanceException` → 400
- `LeaveOverlapException` → 400
- `EntityNotFoundException` → 404
- `AccessDeniedException` → 403
- Generic `Exception` → 500

---

## Docker Compose

**Startup order:**
```
rabbitmq (healthcheck)
  └─► eureka-server (healthcheck)
        ├─► auth-service
        ├─► employee-service
        ├─► leave-service
        ├─► notification-service
        └─► api-gateway (depends on all above)
```

**Environment variables:**

| Variable | Services | Value |
|----------|----------|-------|
| `JWT_SECRET` | api-gateway, auth-service | `mySecretKey256BitsLongForHS256Algorithm!` |
| `RABBITMQ_HOST` | employee, leave, notification | `rabbitmq` |
| `RABBITMQ_USER` | same | `guest` |
| `RABBITMQ_PASS` | same | `guest` |

**Dockerfile pattern (multi-stage, same for all services):**
```dockerfile
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE <PORT>
ENTRYPOINT ["java", "-jar", "app.jar"]
```

---

## Implementation Order

| Step | Task | Verify |
|------|------|--------|
| 1 | Parent `pom.xml` + all module `pom.xml` files | `mvn compile` succeeds |
| 2 | Eureka Server | Dashboard at http://localhost:8761 |
| 3 | Auth Service + JWT | Login returns valid JWT; decode and check claims |
| 4 | API Gateway + JWT filter | 401 on missing token; 200 with valid token |
| 5 | Employee Service + seed data | Same UUIDs as Auth; RabbitMQ event on POST |
| 6 | Leave Service (balance init) | `EmployeeEventListener` creates 3 balance rows |
| 7 | Leave Service (validation + apply) | All 5 validation rules work |
| 8 | Leave Service (approve/reject) | Balance updates correctly; Feign circuit breaker |
| 9 | Notification Service | Logs appear on leave apply/approve/reject |
| 10 | Docker Compose | All 7 containers healthy; full E2E flow works |
| 11 | Postman collection | All scenarios documented and tested |

---

## Postman Collection Structure

```
Leave Management System/
├── Auth/
│   ├── Login - Alice (Manager)
│   ├── Login - Bob (Manager)
│   ├── Login - Charlie (Employee)
│   └── Get Current User
├── Employees/
│   ├── Get All Employees (Manager)
│   ├── Get My Profile
│   ├── Get Employee by ID
│   ├── Get Team Members
│   └── Create Employee
├── Leave Applications/
│   ├── Apply for Leave
│   ├── Get My Leave History
│   ├── Filter by Status (PENDING)
│   ├── Filter by Type & Date Range
│   ├── Cancel Leave
│   ├── Approve Leave (Manager)
│   ├── Reject Leave (Manager)
│   └── Get Team Pending Leaves
├── Leave Balances/
│   ├── Get My Balances
│   └── Get Employee Balances (Manager)
└── Notifications/
    ├── Get My Notifications
    ├── Get All Logs (Manager)
    └── Get Employee Notifications
```

**Postman environment variables:**
```
base_url       = http://localhost:8080
manager_token  = (auto-set by Login test script)
employee_token = (auto-set by Login test script)
employee_id    = e1a2b3c4-0001-0001-0001-000000000003
manager_id     = e1a2b3c4-0001-0001-0001-000000000001
leave_id       = (set dynamically after apply)
```

**Login test script (Postman Tests tab):**
```javascript
const res = pm.response.json();
pm.environment.set("manager_token", res.data.token);
```

---

## Key Pitfalls to Avoid

| Pitfall | Solution |
|---------|----------|
| UUID mismatch between Auth and Employee services | Hardcode identical UUIDs in both `DataSeeder` classes |
| Gateway fails to compile with `spring-web` on classpath | Never add `spring-boot-starter-web` to gateway; `spring-cloud-starter-gateway` already includes WebFlux |
| Services connect to RabbitMQ before it is ready | Use `depends_on` + healthcheck in docker-compose; enable `spring.rabbitmq.listener.simple.retry.enabled=true` |
| Balance double-deduction under concurrent requests | `@Version long version` on `LeaveBalance` for JPA optimistic locking |
| Feign fallback silently allows manager verification to pass | Fallback must return null; service must respond 503 — never approve without a confirmed manager relationship |
| `application.properties` vs Docker env vars conflict | Properties use `${ENV_VAR:default}` syntax; Docker Compose `environment:` overrides them at runtime |

---

## End-to-End Verification

```bash
# 1. Start everything
docker-compose up --build

# 2. Login as manager Alice
POST http://localhost:8080/api/auth/login
Body: { "email": "alice@company.com", "password": "password123" }
# Response: { "data": { "token": "eyJ..." } }

# 3. View Charlie's leave balance (as Alice)
GET http://localhost:8080/api/leaves/balances/e1a2b3c4-0001-0001-0001-000000000003
Authorization: Bearer <alice_token>
# Response: CASUAL: 12/0/0, SICK: 10/0/0, PRIVILEGE: 15/0/0

# 4. Login as employee Charlie
POST http://localhost:8080/api/auth/login
Body: { "email": "charlie@company.com", "password": "password123" }

# 5. Apply for leave (as Charlie)
POST http://localhost:8080/api/leaves
Authorization: Bearer <charlie_token>
Body: { "leaveType": "CASUAL", "startDate": "2026-06-01", "endDate": "2026-06-05", "reason": "Vacation" }
# Response: status = PENDING

# 6. Approve leave (as Alice)
PUT http://localhost:8080/api/leaves/{leaveId}/approve
Authorization: Bearer <alice_token>
Body: { "comment": "Approved. Enjoy!" }
# Response: status = APPROVED

# 7. Verify updated balance
GET http://localhost:8080/api/leaves/balances
Authorization: Bearer <charlie_token>
# Response: CASUAL totalDays=12, usedDays=5, pendingDays=0

# 8. Check notification logs
GET http://localhost:8080/api/notifications/me
Authorization: Bearer <charlie_token>
# Response: 2 log entries (LEAVE_APPLIED + LEAVE_APPROVED)

# 9. Verify Eureka dashboard:   http://localhost:8761
# 10. Verify RabbitMQ UI:       http://localhost:15672  (guest / guest)
```
