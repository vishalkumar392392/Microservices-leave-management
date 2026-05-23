# Microservices Design Document
## Employee Leave Management System

---

## 1. Overview

A backend microservices system that allows employees to apply for leaves, managers to approve or reject requests, and provides real-time visibility into leave balances and notification history.

---

## 2. Architecture Diagram

```
                          ┌─────────────────────────────────────────────────────────────┐
                          │                  Docker Network: lms-network                 │
                          │                                                               │
                          │   Client (Postman / Browser)                                  │
                          │         │                                                      │
                          │         ▼                                                      │
                          │   ┌─────────────────────────────────────┐                    │
                          │   │          API Gateway  :8080          │                    │
                          │   │   • JWT validation (HS256)           │                    │
                          │   │   • Route to downstream services     │                    │
                          │   │   • Injects X-User-Id / X-User-Role  │                    │
                          │   │   • Circuit breaker headers          │                    │
                          │   └──────────┬──────────┬───────────────┘                    │
                          │              │          │                                      │
                          │    ┌─────────┘    ┌─────┘                                    │
                          │    │              │                                            │
                          │    ▼              ▼              ▼              ▼             │
                          │  :8081          :8082          :8083          :8084            │
                          │ ┌──────┐     ┌──────────┐  ┌──────────┐  ┌──────────────┐   │
                          │ │ Auth │     │ Employee │  │  Leave   │  │ Notification │   │
                          │ │ Svc  │     │   Svc    │  │   Svc    │  │    Svc       │   │
                          │ │      │     │  H2 DB   │  │  H2 DB   │  │  H2 DB       │   │
                          │ │ H2DB │     │          │  │          │  │              │   │
                          │ └──────┘     └────┬─────┘  └────┬─────┘  └──────┬───────┘   │
                          │                   │              │               │            │
                          │                   │  Sync (Feign+Circuit Breaker)│            │
                          │                   │◄─────────────┘               │            │
                          │                   │                               │            │
                          │                   └──────────────────────────────┘            │
                          │                        Async: RabbitMQ :5672                  │
                          │                                                               │
                          │  ┌──────────────────────────────────────────────────────┐    │
                          │  │                  Eureka Server  :8761                 │    │
                          │  │         (All services register & discover here)       │    │
                          │  └──────────────────────────────────────────────────────┘    │
                          └─────────────────────────────────────────────────────────────┘

  RabbitMQ Exchange: lms.direct (DirectExchange, durable)
  ┌─────────────────────────────────────────────────────────────────────┐
  │  Routing Key: employee.created  →  employee.created.queue           │
  │       Publisher: Employee Service (DataSeeder + POST /employees)    │
  │       Consumer:  Leave Service (EmployeeEventListener)              │
  │       Action:    Initialize 3 LeaveBalance rows per employee        │
  │                                                                     │
  │  Routing Key: notification.send →  notification.queue              │
  │       Publisher: Leave Service (on apply/approve/reject/cancel)     │
  │       Consumer:  Notification Service (NotificationListener)        │
  │       Action:    Log event to H2 + SLF4J                            │
  └─────────────────────────────────────────────────────────────────────┘
```

---

## 3. Technology Stack

| Layer                  | Technology                              |
|------------------------|-----------------------------------------|
| Language               | Java 17                                 |
| Framework              | Spring Boot 3.2.5                       |
| Cloud                  | Spring Cloud 2023.0.1                   |
| API Gateway            | Spring Cloud Gateway (WebFlux/Reactive) |
| Service Discovery      | Netflix Eureka                          |
| Authentication         | Spring Security + JJWT 0.11.5 (HS256)  |
| Inter-service (sync)   | OpenFeign + Resilience4j Circuit Breaker|
| Inter-service (async)  | Spring AMQP + RabbitMQ 3                |
| Database               | H2 In-memory + Spring Data JPA          |
| Distributed Tracing    | Micrometer Tracing (Brave bridge)       |
| Containerization       | Docker + Docker Compose                 |
| Health Checks          | Spring Boot Actuator                    |

---

## 4. Service Descriptions

### 4.1 Eureka Server (Port 8761)
- Central service registry; all microservices register on startup
- API Gateway uses Eureka for load-balanced routing (`lb://service-name`)
- Self-preservation disabled for fast development feedback
- Health endpoint: `GET /actuator/health`

### 4.2 API Gateway (Port 8080)
- Single entry point for all client requests
- **JWT Authentication Filter** (GlobalFilter, Order=-1):
  - Skips `/api/auth/**` (public login endpoint)
  - Validates HS256-signed JWT from `Authorization: Bearer <token>` header
  - Returns `401` if token is missing, malformed, or expired
  - Injects `X-User-Id`, `X-User-Role`, `X-User-Email` headers into downstream requests
- Routes traffic via Eureka service discovery
- Downstream services require no JWT libraries — they read injected headers

### 4.3 Auth Service (Port 8081)
- Issues and validates JWT tokens
- Spring Security with stateless session, BCrypt password hashing
- Pre-seeded users (5 total) with fixed UUIDs matching Employee Service
- JWT claims: `sub` (userId UUID), `role`, `email`, `iat`, `exp` (24h)

### 4.4 Employee Service (Port 8082)
- CRUD for employee profiles
- On every employee creation (seeder + POST), publishes `EmployeeCreatedEvent` to RabbitMQ
- Role-based access via `X-User-Role` header (no JWT library)
- Pagination support on `GET /api/employees`

### 4.5 Leave Service (Port 8083) — Most Complex
- Manages leave applications and leave balances
- **Balance initialization**: Listens for `EmployeeCreatedEvent` via RabbitMQ → creates 3 `LeaveBalance` rows (CASUAL=12, SICK=10, PRIVILEGE=15 days)
- **Apply flow**: Validates 5 rules → saves PENDING application → increments `pendingDays` → publishes `NotificationEvent`
- **Approve flow**: Feign call to Employee Service to verify manager relationship → marks APPROVED → moves `pendingDays` to `usedDays` → publishes notification
- **Reject flow**: Same manager check → marks REJECTED → restores `pendingDays` to 0 → publishes notification
- **Optimistic locking** (`@Version`) on `LeaveBalance` prevents race conditions under concurrent requests
- **Circuit Breaker** (Resilience4j): if Employee Service is down during approval, returns 503 — approval is never allowed without verified manager relationship

### 4.6 Notification Service (Port 8084)
- Listens on `notification.queue` via RabbitMQ
- Logs every event with SLF4J and persists to `notification_logs` H2 table
- REST endpoints to query notification history per user or globally

---

## 5. Data Models

### Auth Service — `users` table
| Column    | Type    | Notes                          |
|-----------|---------|--------------------------------|
| id        | UUID    | Fixed UUID, matches Employee   |
| email     | VARCHAR | Unique                         |
| password  | VARCHAR | BCrypt encoded                 |
| role      | ENUM    | EMPLOYEE / MANAGER             |
| full_name | VARCHAR |                                |
| active    | BOOLEAN | Default true                   |

### Employee Service — `employees` table
| Column       | Type      | Notes                         |
|--------------|-----------|-------------------------------|
| id           | UUID      | Same UUID as Auth user         |
| full_name    | VARCHAR   |                               |
| email        | VARCHAR   | Unique                        |
| role         | ENUM      | EMPLOYEE / MANAGER            |
| department   | VARCHAR   |                               |
| manager_id   | UUID      | NULL for managers             |
| joining_date | DATE      |                               |
| active       | BOOLEAN   |                               |

### Leave Service — `leave_balances` table
| Column      | Type  | Notes                                       |
|-------------|-------|---------------------------------------------|
| id          | UUID  | Auto-generated                              |
| employee_id | UUID  |                                             |
| leave_type  | ENUM  | CASUAL / SICK / PRIVILEGE                   |
| leave_year  | INT   | Named `leave_year` (H2 keyword conflict)    |
| total_days  | INT   | CASUAL=12, SICK=10, PRIVILEGE=15            |
| used_days   | INT   | Incremented on APPROVED                     |
| pending_days| INT   | Incremented on PENDING, reset on resolution |
| version     | LONG  | JPA optimistic lock                         |

### Leave Service — `leave_applications` table
| Column          | Type      | Notes                         |
|-----------------|-----------|-------------------------------|
| id              | UUID      | Auto-generated                |
| employee_id     | UUID      |                               |
| leave_type      | ENUM      | CASUAL / SICK / PRIVILEGE     |
| start_date      | DATE      |                               |
| end_date        | DATE      |                               |
| number_of_days  | INT       | Weekdays only (Mon–Fri)       |
| reason          | VARCHAR   |                               |
| status          | ENUM      | PENDING/APPROVED/REJECTED/CANCELLED |
| manager_id      | UUID      | Set on approve/reject         |
| manager_comment | VARCHAR   |                               |
| applied_at      | TIMESTAMP | @PrePersist                   |
| action_taken_at | TIMESTAMP |                               |

### Notification Service — `notification_logs` table
| Column          | Type      | Notes           |
|-----------------|-----------|-----------------|
| id              | UUID      | Auto-generated  |
| recipient_id    | VARCHAR   | Employee UUID   |
| recipient_email | VARCHAR   |                 |
| subject         | VARCHAR   |                 |
| message         | VARCHAR   |                 |
| type            | VARCHAR   | LEAVE_APPLIED etc |
| received_at     | TIMESTAMP | @PrePersist     |
| processed       | BOOLEAN   | Default true    |

---

## 6. Business Validation Rules (Leave Service)

| # | Rule | Error |
|---|------|-------|
| 1 | `startDate >= today` | 400 — Start date cannot be in the past |
| 2 | `endDate >= startDate` | 400 — End date must be on or after start date |
| 3 | Weekdays between start–end >= 1 | 400 — Must include at least one working day |
| 4 | `availableDays >= numberOfDays` | 400 — Insufficient leave balance |
| 5 | No PENDING/APPROVED application overlaps date range | 400 — Leave overlaps with existing application |

---

## 7. Inter-Service Communication

### 7.1 Synchronous — OpenFeign (Leave → Employee)
Used during **approve/reject** to verify the manager–employee relationship.

```
Leave Service  ──Feign GET /api/employees/{id}──►  Employee Service
                ◄── EmployeeResponse (with managerId) ──
```

**Circuit Breaker (Resilience4j):**
- Sliding window: 5 calls
- Failure threshold: 50%
- Wait in open state: 10s
- Timeout per call: 3s
- Fallback: returns `null` → leave service responds `503 Service Unavailable`
- **Approval is never allowed when Employee Service is unreachable**

### 7.2 Asynchronous — RabbitMQ

| Event | Publisher | Consumer | Trigger | Effect |
|-------|-----------|----------|---------|--------|
| `EmployeeCreatedEvent` | Employee Svc | Leave Svc | Employee created | Initialize 3 leave balances |
| `NotificationEvent` | Leave Svc | Notification Svc | Apply/Approve/Reject/Cancel | Log notification |

Exchange: `lms.direct` (DirectExchange, durable=true)
All queues: durable=true, JSON serialization via Jackson2JsonMessageConverter

---

## 8. JWT Authentication Flow

```
1. POST /api/auth/login { email, password }
   └─► Auth Service validates BCrypt password
   └─► Returns JWT: { sub: userId, role, email, iat, exp }

2. Client sends: Authorization: Bearer <JWT>

3. API Gateway JwtAuthenticationFilter:
   ├── Path starts with /api/auth/ → skip (pass through)
   ├── No Authorization header → 401 Unauthorized
   ├── Invalid/expired token → 401 Unauthorized
   └── Valid token → mutate request, inject headers:
         X-User-Id:    <userId UUID>
         X-User-Role:  EMPLOYEE | MANAGER
         X-User-Email: user@company.com

4. Downstream services read headers directly — no JWT parsing needed
   Role enforcement in controllers via X-User-Role header
```

---

## 9. Pre-seeded Data

| UUID | Email | Role | Manager |
|------|-------|------|---------|
| e1a2b3c4-0001-0001-0001-000000000001 | alice@company.com | MANAGER | — |
| e1a2b3c4-0001-0001-0001-000000000002 | bob@company.com | MANAGER | — |
| e1a2b3c4-0001-0001-0001-000000000003 | charlie@company.com | EMPLOYEE | Alice |
| e1a2b3c4-0001-0001-0001-000000000004 | diana@company.com | EMPLOYEE | Alice |
| e1a2b3c4-0001-0001-0001-000000000005 | evan@company.com | EMPLOYEE | Bob |

Password for all: `password123`

---

## 10. Docker Compose Startup Order

```
rabbitmq (healthcheck: rabbitmq-diagnostics ping)
  └─► eureka-server (healthcheck: /actuator/health)
        ├─► auth-service
        ├─► employee-service    (publishes EmployeeCreatedEvents on start)
        ├─► leave-service       (consumes EmployeeCreatedEvents → init balances)
        ├─► notification-service
        └─► api-gateway         (last — depends on all services)
```

---

## 11. Cross-Cutting Concerns

| Concern | Implementation |
|---------|---------------|
| Authentication | JWT validated at Gateway; secret via `JWT_SECRET` env var |
| Authorization | `X-User-Role` header checked in each controller |
| Circuit Breaker | Resilience4j on Leave→Employee Feign call |
| Global Exception Handling | `@RestControllerAdvice` per service; standard `ApiResponse<T>` wrapper |
| Distributed Tracing | `micrometer-tracing-bridge-brave` in all services |
| Logging | SLF4J + Logback; Notification Service logs all async events |
| Health Checks | `GET /actuator/health` on all services |
| Optimistic Locking | `@Version` on `LeaveBalance` prevents balance double-spend |

### Standard API Response Wrapper
```json
{
  "success": true,
  "message": "Human-readable status",
  "data": { },
  "timestamp": "2026-05-22T10:00:00"
}
```

---

## 12. Assumptions

1. Leave balances are initialized for the **current calendar year** only. A new year requires restarting or re-triggering employee events.
2. Weekends (Saturday/Sunday) are automatically excluded from leave day calculations.
3. The system does **not** integrate with real email/SMS. Notifications are logged to the database only.
4. H2 in-memory databases reset on container restart — suitable for demo/development. For production, replace with PostgreSQL.
5. JWT secret is shared between `api-gateway` and `auth-service` via the `JWT_SECRET` environment variable.
6. A manager can only approve/reject leaves for employees where `employee.managerId == manager's UUID` (verified via Feign).
