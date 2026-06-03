# Leave Management System — API Request Flow Documentation

> **Generated:** 2026-05-22  
> **Architecture:** 6 Docker containers on `lms-network` bridge  
> **Entry point for all requests:** API Gateway → `localhost:8080`

---

## Table of Contents

1. [System Architecture](#1-system-architecture)
2. [Gateway JWT Filter — How It Works](#2-gateway-jwt-filter--how-it-works)
3. [Authentication Flows](#3-authentication-flows)
   - 3.1 POST /api/auth/signup
   - 3.2 POST /api/auth/login
   - 3.3 GET /api/auth/me
4. [Employee Flows](#4-employee-flows)
   - 4.1 GET /api/employees
   - 4.2 GET /api/employees/me
   - 4.3 GET /api/employees/{id}
   - 4.4 GET /api/employees/team/{managerId}
   - 4.5 POST /api/employees
   - 4.6 PUT /api/employees/{id}
5. [Leave Application Flows](#5-leave-application-flows)
   - 5.1 POST /api/leaves
   - 5.2 GET /api/leaves
   - 5.3 GET /api/leaves/{id}
   - 5.4 PUT /api/leaves/{id}/cancel
   - 5.5 PUT /api/leaves/{id}/approve
   - 5.6 PUT /api/leaves/{id}/reject
   - 5.7 GET /api/leaves/team
6. [Leave Balance Flows](#6-leave-balance-flows)
   - 6.1 GET /api/leaves/balances
   - 6.2 GET /api/leaves/balances/{employeeId}
7. [Notification Flows](#7-notification-flows)
   - 7.1 GET /api/notifications/me
   - 7.2 GET /api/notifications
   - 7.3 GET /api/notifications/employee/{id}
8. [Async Event Flows — RabbitMQ](#8-async-event-flows--rabbitmq)
9. [Pre-Seeded Test Data](#9-pre-seeded-test-data)
10. [Resilience Patterns Summary](#10-resilience-patterns-summary)

---

## 1. System Architecture

```
                              ┌───────────────────────────────────────────────┐
                              │              Docker Network: lms-network        │
                              │                                                │
  CLIENT                      │  ┌─────────────┐      ┌──────────────────┐   │
  (Postman /                  │  │   RabbitMQ   │      │  Eureka Server   │   │
   Browser)                   │  │  :5672/15672 │      │     :8761        │   │
     │                        │  └──────┬───────┘      └────────┬─────────┘   │
     │ HTTP                   │         │ AMQP                  │ Registry    │
     ▼                        │  ┌──────┴────────────────────────┼──────────┐ │
  ┌──────────┐                │  │                               │          │ │
  │   API    │ :8080          │  │  ┌─────────────┐  ┌──────────────────┐  │ │
  │ Gateway  │────────────────┼──┼──│ auth-service│  │employee-service  │  │ │
  └──────────┘                │  │  │   :8081     │  │    :8082         │  │ │
       │                      │  │  └─────────────┘  └──────────────────┘  │ │
       │ routes via Eureka    │  │                                          │ │
       │                      │  │  ┌─────────────┐  ┌──────────────────┐  │ │
       │                      │  │  │leave-service│  │notification-svc  │  │ │
       │                      │  │  │   :8083     │  │    :8084         │  │ │
       │                      │  │  └─────────────┘  └──────────────────┘  │ │
       │                      │  └──────────────────────────────────────────┘ │
       │                      └───────────────────────────────────────────────┘
```

### Service Port Map

| Service            | Port | DB               | Registers to Eureka |
|--------------------|------|------------------|----------------------|
| api-gateway        | 8080 | —                | Yes (client)         |
| auth-service       | 8081 | H2 (authdb)      | Yes                  |
| employee-service   | 8082 | H2 (employeedb)  | Yes                  |
| leave-service      | 8083 | H2 (leavedb)     | Yes                  |
| notification-service | 8084 | H2 (notificationdb) | Yes              |
| eureka-server      | 8761 | —                | No (server)          |
| rabbitmq           | 5672 | —                | —                    |
| rabbitmq-console   | 15672 | —               | —                    |

### RabbitMQ Exchange & Queue Map

```
Exchange: lms.direct (DirectExchange, durable)

  Routing Key              Queue                      Consumed By
  ─────────────────────────────────────────────────────────────────
  user.registered    →  user.registered.queue    →  employee-service
  employee.created   →  employee.created.queue   →  leave-service
  notification.send  →  notification.queue       →  notification-service
```

---

## 2. Gateway JWT Filter — How It Works

Every request (except `/api/auth/**`) passes through the `JwtAuthenticationFilter` in the API Gateway before being forwarded downstream.

```
Incoming Request
      │
      ▼
  Path starts with /api/auth/ ?
      │                    │
     YES                   NO
      │                    │
      │              Authorization header present?
      │                    │                │
      │                   YES               NO
      │                    │                │
      │              starts with            └──→ 401 UNAUTHORIZED
      │              "Bearer " ?
      │                    │
      │              Token valid (HMAC-SHA256) ?
      │                    │                │
      │                   YES               NO
      │                    │                │
      │              Extract claims:        └──→ 401 UNAUTHORIZED
      │               - subject → X-User-Id
      │               - role    → X-User-Role
      │               - email   → X-User-Email
      │                    │
      └────────────────────┘
                           │
                           ▼
              Forward to downstream service
              (with injected headers)
```

**Key facts about the JWT:**
- **Algorithm:** HS256
- **Secret:** `mySecretKey256BitsLongForHS256Algorithm!` (set via env var `JWT_SECRET`)
- **Expiry:** 86400000 ms = 24 hours
- **Claims embedded:** `role` (EMPLOYEE or MANAGER), `email`
- **Subject:** the user's UUID (`userId`)
- The same secret is used by both `auth-service` (to sign) and `api-gateway` (to verify)

---

## 3. Authentication Flows

### 3.1 POST /api/auth/signup

**Who calls it:** Anyone (no token required — gateway skips JWT for `/api/auth/**`)

**Request body:**
```json
{
  "email": "john@company.com",
  "password": "password123",
  "fullName": "John Doe",
  "role": "EMPLOYEE",
  "department": "Engineering",
  "managerId": "e1a2b3c4-0001-0001-0001-000000000001"
}
```

**Step-by-step flow:**

```
Client
  │
  │  POST http://localhost:8080/api/auth/signup
  ▼
API Gateway (:8080)
  │  Path = /api/auth/signup → SKIP JWT validation
  │  Route rule: /api/auth/** → lb://auth-service
  │  Resolves auth-service IP via Eureka
  │
  ▼
auth-service (:8081)  [AuthController → AuthService]
  │
  ├─ 1. Check email not already registered (UserRepository.findByEmail)
  │     └─ If exists → throw IllegalArgumentException → 400 Bad Request
  │
  ├─ 2. Validate fullName not blank, password >= 6 chars
  │
  ├─ 3. Create User entity:
  │     id = UUID.randomUUID()
  │     email, password (BCrypt hashed), fullName, role, active=true
  │     Save to H2 (users table)
  │
  ├─ 4. Publish UserRegisteredEvent to RabbitMQ [ASYNC, fire-and-forget]
  │     Exchange: lms.direct
  │     Routing Key: user.registered
  │     Payload: { userId, email, fullName, role, department, managerId, joiningDate, year }
  │
  ├─ 5. Generate JWT token (JwtService)
  │     Subject = userId, claims: role + email, expires in 24h
  │
  └─ 6. Return 201 Created
        { token, userId, email, role, fullName }

[Meanwhile — ASYNC]
  ▼
RabbitMQ (lms.direct, key: user.registered)
  │
  ▼
employee-service (:8082)  [UserRegisteredListener]
  │
  ├─ 1. Check if employee already exists (by userId)
  │     └─ If yes → skip (idempotent)
  │
  ├─ 2. Create Employee entity with same UUID as userId
  │     Save to H2 (employees table)
  │
  └─ 3. Publish EmployeeCreatedEvent [ASYNC]
        Exchange: lms.direct
        Routing Key: employee.created
        Payload: { employeeId, email, fullName, joiningDate, year }
        (With Resilience4j Retry — 3 attempts, 500ms backoff)
  │
  ▼
RabbitMQ (lms.direct, key: employee.created)
  │
  ▼
leave-service (:8083)  [EmployeeEventListener]
  │
  └─ Initialize leave balances for the new employee:
        CASUAL    → 12 days
        SICK      → 10 days
        PRIVILEGE → 15 days
     (Idempotent — skips if record already exists)
     Saves to H2 (leave_balances table)
```

**Result:** Client immediately gets a JWT and user info (201). In the background, an employee profile and leave balances are created asynchronously via RabbitMQ. The client can start using the JWT token right away.

---

### 3.2 POST /api/auth/login

**Who calls it:** Any registered user (no token required)

**Request body:**
```json
{
  "email": "alice@company.com",
  "password": "password123"
}
```

**Step-by-step flow:**

```
Client
  │
  │  POST http://localhost:8080/api/auth/login
  ▼
API Gateway (:8080)
  │  Path = /api/auth/login → SKIP JWT validation
  │  Route: lb://auth-service
  ▼
auth-service (:8081)  [AuthController → AuthService.login]
  │
  ├─ 1. Find user by email (UserRepository.findByEmail)
  │     └─ Not found → throw BadCredentialsException → 401
  │
  ├─ 2. Check user.isActive()
  │     └─ Inactive → throw BadCredentialsException → 401
  │
  ├─ 3. BCrypt match: request.password vs stored hash
  │     └─ No match → throw BadCredentialsException → 401
  │
  ├─ 4. Generate JWT token
  │     Subject = userId, claims: role + email, expires 24h
  │
  └─ 5. Return 200 OK
        { token, userId, email, role, fullName }
```

**Result:** Client receives JWT. No async events are published on login.

---

### 3.3 GET /api/auth/me

**Who calls it:** Any authenticated user (token required, but gateway skips validation for `/api/auth/**` — auth-service handles it internally)

**Headers:** `Authorization: Bearer <token>`

**Step-by-step flow:**

```
Client
  │
  │  GET http://localhost:8080/api/auth/me
  │  Authorization: Bearer <token>
  ▼
API Gateway (:8080)
  │  Path = /api/auth/me → SKIP JWT validation (auth/** bypass)
  │  Route: lb://auth-service
  ▼
auth-service (:8081)  [AuthController.getCurrentUser]
  │
  ├─ X-User-Id header present? (normally not, since gateway skipped injection)
  │     └─ If absent: parse Authorization header directly using JwtService
  │        → extract userId from token subject
  │
  ├─ 1. Load User from DB by userId
  │     └─ Not found → 401 Unauthorized
  │
  └─ 2. Return 200 OK
        { id, email, role, fullName, active }
```

**Result:** Returns current user's profile from auth-service's own DB.

---

## 4. Employee Flows

> All employee endpoints require a valid JWT. The gateway validates the token and injects `X-User-Id`, `X-User-Role`, `X-User-Email` headers before forwarding.

### 4.1 GET /api/employees — List All Employees

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

```
Client
  │
  │  GET http://localhost:8080/api/employees?page=0&size=10
  ▼
API Gateway (:8080)
  │  1. JWT validated → X-User-Role = "MANAGER", X-User-Id = managerId
  │  2. Route: /api/employees/** → lb://employee-service
  ▼
employee-service (:8082)  [EmployeeController.getAllEmployees]
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  └─ Bulkhead(employee-read, max 20 concurrent calls)
     EmployeeRepository.findAll(pageable)
     Sorted by fullName ASC, paginated
     Return 200 OK  { Page<EmployeeResponse> }
```

**Result:** Paginated list of all employees. Bulkhead protects against thread exhaustion under high load.

---

### 4.2 GET /api/employees/me — Get My Profile

**Who can call:** Any authenticated user (EMPLOYEE or MANAGER)

**Headers:** `Authorization: Bearer <token>`

```
Client
  │
  │  GET http://localhost:8080/api/employees/me
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Id = <calling user's UUID>
  ▼
employee-service (:8082)  [EmployeeController.getMyProfile]
  │
  └─ EmployeeRepository.findById(X-User-Id)
     └─ Not found → 404 EntityNotFoundException
     Return 200 OK  { EmployeeResponse }
```

**Result:** Returns the calling user's own employee profile.

---

### 4.3 GET /api/employees/{id} — Get Employee by ID

**Who can call:** MANAGER (any employee) or EMPLOYEE (only their own ID)

**Headers:** `Authorization: Bearer <token>`

```
Client
  │
  │  GET http://localhost:8080/api/employees/{id}
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Id, X-User-Role injected
  ▼
employee-service (:8082)  [EmployeeController.getEmployeeById]
  │
  ├─ Role check:
  │   - MANAGER → can access any employee ID
  │   - EMPLOYEE → can only access if X-User-Id == {id}
  │   └─ Violation → 403 Forbidden
  │
  └─ EmployeeRepository.findById(id)
     └─ Not found → 404
     Return 200 OK  { EmployeeResponse }
```

---

### 4.4 GET /api/employees/team/{managerId} — Get Team Members

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

```
Client
  │
  │  GET http://localhost:8080/api/employees/team/{managerId}
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER"
  ▼
employee-service (:8082)  [EmployeeController.getTeamMembers]
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  └─ Bulkhead(employee-read, max 20 concurrent)
     EmployeeRepository.findByManagerId(managerId)
     Return 200 OK  { List<EmployeeResponse> }
```

**Result:** Returns all employees whose `managerId` field matches the provided UUID.

---

### 4.5 POST /api/employees — Create Employee (Direct/Manual)

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

**Request body:**
```json
{
  "fullName": "New Employee",
  "email": "new@company.com",
  "role": "EMPLOYEE",
  "department": "Engineering",
  "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
  "joiningDate": "2026-05-22"
}
```

**Step-by-step flow:**

```
Client
  │
  │  POST http://localhost:8080/api/employees
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER"
  ▼
employee-service (:8082)  [EmployeeController.createEmployee]
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  ├─ Create Employee entity:
  │   id = UUID.randomUUID()
  │   Save to H2 (employees table)
  │
  └─ Publish EmployeeCreatedEvent [ASYNC]
        Exchange: lms.direct
        Routing Key: employee.created
        Payload: { employeeId, email, fullName, joiningDate, year }
        (Retry: 3 attempts, 500ms backoff via Resilience4j)
     Return 201 Created { EmployeeResponse }

[Meanwhile — ASYNC]
  ▼
RabbitMQ → leave-service  [EmployeeEventListener]
  └─ initializeBalances:
        CASUAL → 12, SICK → 10, PRIVILEGE → 15
        Saved to leave_balances table
```

**Result:** Employee is created immediately. Leave balances are initialized asynchronously via RabbitMQ. Note: This path creates an employee WITHOUT a corresponding auth user — login requires a separate signup.

---

### 4.6 PUT /api/employees/{id} — Update Employee

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

```
Client
  │
  │  PUT http://localhost:8080/api/employees/{id}
  │  Body: { any subset of: fullName, email, role, department, managerId, joiningDate }
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER"
  ▼
employee-service (:8082)  [EmployeeController.updateEmployee]
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  ├─ Load Employee by ID
  │   └─ Not found → 404
  │
  ├─ Partial update — only non-null fields in request are applied
  │
  └─ Save to H2
     Return 200 OK { EmployeeResponse }
```

**Result:** Partial update — only provided fields are changed. No async events on update.

---

## 5. Leave Application Flows

> All leave endpoints require JWT. Gateway injects `X-User-Id`, `X-User-Role`, `X-User-Email`.

### 5.1 POST /api/leaves — Apply for Leave

**Who can call:** EMPLOYEE only

**Headers:** `Authorization: Bearer <employee-token>`

**Request body:**
```json
{
  "leaveType": "CASUAL",
  "startDate": "2026-06-01",
  "endDate": "2026-06-03",
  "reason": "Personal work"
}
```

**Step-by-step flow:**

```
Client
  │
  │  POST http://localhost:8080/api/leaves
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "EMPLOYEE", X-User-Id = employeeId
  │  Route: /api/leaves/** → lb://leave-service
  ▼
leave-service (:8083)  [LeaveApplicationController → LeaveApplicationService.applyLeave]
  │
  ├─ Check X-User-Role == "EMPLOYEE"
  │   └─ Not EMPLOYEE → 403 Forbidden
  │
  ├─ 1. Calculate numberOfDays = countWeekdays(startDate, endDate)
  │     (only Mon-Fri count; weekends are excluded)
  │
  ├─ 2. Load LeaveBalance for (employeeId, leaveType, currentYear)
  │     └─ If not found → auto-initialize balances then retry
  │
  ├─ 3. Validation (LeaveValidationService):
  │     a. startDate not in the past → IllegalArgumentException
  │     b. endDate >= startDate → IllegalArgumentException
  │     c. numberOfDays > 0 (at least 1 weekday) → IllegalArgumentException
  │     d. availableDays (= total - used - pending) >= numberOfDays
  │        └─ Insufficient → InsufficientLeaveBalanceException → 422
  │     e. No overlapping PENDING/APPROVED application
  │        └─ Overlap found → LeaveOverlapException → 409
  │
  ├─ 4. Create LeaveApplication entity:
  │     { employeeId, leaveType, startDate, endDate, numberOfDays, reason,
  │       status=PENDING, appliedAt=now() }
  │     Save to H2 (leave_applications table)
  │
  ├─ 5. Increment balance.pendingDays += numberOfDays
  │     Save LeaveBalance (Optimistic lock via @Version)
  │
  └─ 6. Publish NotificationEvent [ASYNC, fire-and-forget]
        Exchange: lms.direct
        Routing Key: notification.send
        Payload: {
          recipientId: employeeId,
          recipientEmail: employee's email,
          subject: "Leave Application Submitted",
          message: "Your {leaveType} leave from {start} to {end} is PENDING",
          type: "LEAVE_APPLIED"
        }
     Return 201 Created { LeaveApplicationResponse }

[Meanwhile — ASYNC]
  ▼
RabbitMQ → notification-service (:8084)  [NotificationListener → NotificationService]
  │
  └─ Log notification details
     Save NotificationLog to H2 (notification_logs table)
     { recipientId, recipientEmail, subject, message, type, processed=true }
```

**Result:** Leave application is created in PENDING state immediately. Employee's `pendingDays` is incremented to reserve the balance. A notification is queued asynchronously.

---

### 5.2 GET /api/leaves — Get My Leaves

**Who can call:** Any authenticated user (EMPLOYEE or MANAGER — both see their own leaves)

**Headers:** `Authorization: Bearer <token>`

```
Client
  │
  │  GET http://localhost:8080/api/leaves
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Id = userId
  ▼
leave-service (:8083)  [LeaveApplicationController → LeaveApplicationService.getMyLeaves]
  │
  └─ Bulkhead(leave-read, max 20 concurrent)
     LeaveApplicationRepository.findByEmployeeId(employeeId)
     Return 200 OK { List<LeaveApplicationResponse> }
```

---

### 5.3 GET /api/leaves/{id} — Get Leave by ID

**Who can call:** Any authenticated user

**Headers:** `Authorization: Bearer <token>`

```
Client
  │
  │  GET http://localhost:8080/api/leaves/{id}
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Id, X-User-Role injected
  ▼
leave-service (:8083)  [LeaveApplicationController → LeaveApplicationService.getLeaveById]
  │
  ├─ Load LeaveApplication by id
  │   └─ Not found → 404
  │
  ├─ Authorization check:
  │   - MANAGER → can view any application
  │   - EMPLOYEE → can only view their own (application.employeeId == X-User-Id)
  │   └─ Violation → 403 Forbidden
  │
  └─ Return 200 OK { LeaveApplicationResponse }
```

---

### 5.4 PUT /api/leaves/{id}/cancel — Cancel Leave

**Who can call:** EMPLOYEE only (own leaves only)

**Headers:** `Authorization: Bearer <employee-token>`

**Step-by-step flow:**

```
Client
  │
  │  PUT http://localhost:8080/api/leaves/{id}/cancel
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "EMPLOYEE", X-User-Id = employeeId
  ▼
leave-service (:8083)  [LeaveApplicationController → LeaveApplicationService.cancelLeave]
  │
  ├─ Check X-User-Role == "EMPLOYEE"
  │   └─ Not EMPLOYEE → 403 Forbidden
  │
  ├─ Load LeaveApplication by id
  │   └─ Not found → 404
  │
  ├─ Ownership check:
  │   application.employeeId == X-User-Id
  │   └─ Not owner → 403 SecurityException
  │
  ├─ Status check:
  │   application.status == PENDING
  │   └─ Not PENDING → IllegalStateException → 422
  │
  ├─ Update: application.status = CANCELLED
  │   Save to H2
  │
  ├─ Decrement: balance.pendingDays -= numberOfDays
  │   Save LeaveBalance
  │
  └─ Publish NotificationEvent [ASYNC]
        type: "LEAVE_CANCELLED"
        subject: "Leave Application Cancelled"
        message: "Your {leaveType} leave from {start} to {end} has been CANCELLED"
     Return 200 OK { LeaveApplicationResponse }

[Meanwhile — ASYNC]
  ▼
RabbitMQ → notification-service
  └─ Save NotificationLog (processed=true)
```

**Result:** Only PENDING leaves can be cancelled. `pendingDays` is released back to available balance.

---

### 5.5 PUT /api/leaves/{id}/approve — Approve Leave

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

**Request body:**
```json
{
  "comment": "Approved. Enjoy your time off."
}
```

**Step-by-step flow:**

```
Client
  │
  │  PUT http://localhost:8080/api/leaves/{id}/approve
  │  Body: { "comment": "..." }
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER", X-User-Id = managerId
  ▼
leave-service (:8083)  [LeaveApplicationController → LeaveApplicationService.approveLeave]
  │   (protected by CircuitBreaker: employee-service)
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  ├─ Load LeaveApplication by id
  │   └─ Not found → 404
  │
  ├─ Status check:
  │   application.status == PENDING
  │   └─ Not PENDING → IllegalStateException → 422
  │
  ├─ Manager relationship check (via Feign → employee-service):
  │     GET /api/employees/{employeeId}
  │          Headers: X-User-Id = managerId, X-User-Role = "MANAGER"
  │   ───────────────────────────────────────────────────────────────
  │   employee-service (:8082) responds with EmployeeResponse
  │     Check employee.managerId == managerId (calling manager)
  │     └─ Mismatch → SecurityException → 403
  │   ───────────────────────────────────────────────────────────────
  │     CircuitBreaker: if employee-service is down (>50% failure in 5 calls),
  │       circuit opens for 10s → fallback re-throws the error
  │
  ├─ Update:
  │   application.status = APPROVED
  │   application.managerId = managerId
  │   application.managerComment = comment
  │   application.actionTakenAt = now()
  │   Save to H2
  │
  ├─ Update LeaveBalance:
  │   balance.pendingDays -= numberOfDays
  │   balance.usedDays += numberOfDays
  │   Save LeaveBalance (Optimistic Lock @Version)
  │
  └─ Publish NotificationEvent [ASYNC] → employee
        type: "LEAVE_APPROVED"
        subject: "Leave Application Approved"
        message: "Your {leaveType} leave from {start} to {end} has been APPROVED. Comment: {comment}"
     Return 200 OK { LeaveApplicationResponse }

[Meanwhile — ASYNC]
  ▼
RabbitMQ → notification-service
  └─ Save NotificationLog for the employee (processed=true)
```

**Result:** Leave moves from PENDING to APPROVED. Balance shifts from `pendingDays` to `usedDays`. Employee receives a notification. Manager–employee relationship is verified via Feign call to employee-service (circuit-breaker protected).

---

### 5.6 PUT /api/leaves/{id}/reject — Reject Leave

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

**Step-by-step flow:**

```
Client
  │
  │  PUT http://localhost:8080/api/leaves/{id}/reject
  │  Body: { "comment": "Insufficient staffing for that period." }
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER", X-User-Id = managerId
  ▼
leave-service (:8083)  [LeaveApplicationController → LeaveApplicationService.rejectLeave]
  │   (protected by CircuitBreaker: employee-service)
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  ├─ Load LeaveApplication by id
  │   └─ Not found → 404
  │
  ├─ Status check: PENDING only
  │   └─ Not PENDING → 422
  │
  ├─ Manager relationship check (via Feign → employee-service):
  │   Same as approve — verifies employee.managerId == calling manager
  │   (CircuitBreaker protected, fallback re-throws business exceptions)
  │
  ├─ Update:
  │   application.status = REJECTED
  │   application.managerId = managerId
  │   application.managerComment = comment
  │   application.actionTakenAt = now()
  │   Save to H2
  │
  ├─ Update LeaveBalance:
  │   balance.pendingDays -= numberOfDays
  │   (NO increment to usedDays — days are released back to available)
  │   Save LeaveBalance
  │
  └─ Publish NotificationEvent [ASYNC] → employee
        type: "LEAVE_REJECTED"
        subject: "Leave Application Rejected"
        message: "Your {leaveType} leave from {start} to {end} has been REJECTED. Comment: {comment}"
     Return 200 OK { LeaveApplicationResponse }

[Meanwhile — ASYNC]
  ▼
RabbitMQ → notification-service
  └─ Save NotificationLog for the employee (processed=true)
```

**Result:** Rejection frees the reserved balance (pendingDays drops, usedDays unchanged).

---

### 5.7 GET /api/leaves/team — Get Team Pending Leaves

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

**Step-by-step flow:**

```
Client
  │
  │  GET http://localhost:8080/api/leaves/team
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER", X-User-Id = managerId
  ▼
leave-service (:8083)  [LeaveApplicationController → LeaveApplicationService.getTeamPendingLeaves]
  │   (protected by CircuitBreaker + Bulkhead)
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  ├─ Feign call → employee-service:
  │     GET /api/employees/team/{managerId}
  │          Headers: X-User-Id = managerId, X-User-Role = "MANAGER"
  │   ─────────────────────────────────────────────────────────────
  │   employee-service (:8082)
  │     EmployeeRepository.findByManagerId(managerId)
  │     Returns List<EmployeeResponse>
  │   ─────────────────────────────────────────────────────────────
  │     CircuitBreaker: on failure → fallback returns []
  │
  ├─ Extract employeeIds from the team list
  │
  ├─ Bulkhead(leave-read, max 20 concurrent)
  │   LeaveApplicationRepository
  │     .findByEmployeeIdInAndStatus(employeeIds, PENDING)
  │
  └─ Return 200 OK { List<LeaveApplicationResponse> }
```

**Result:** Returns all PENDING leave applications for the manager's entire team. The team list is fetched live from employee-service via Feign.

---

## 6. Leave Balance Flows

### 6.1 GET /api/leaves/balances — Get My Leave Balances

**Who can call:** Any authenticated user

**Headers:** `Authorization: Bearer <token>`

```
Client
  │
  │  GET http://localhost:8080/api/leaves/balances
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Id = userId
  ▼
leave-service (:8083)  [LeaveBalanceController → LeaveBalanceService.getBalances]
  │
  ├─ Load all balances for (employeeId, currentYear)
  │
  ├─ If no balances exist yet → auto-initialize:
  │     CASUAL → 12, SICK → 10, PRIVILEGE → 15
  │
  └─ Return 200 OK
     [
       { leaveType: "CASUAL",    total: 12, used: 0, pending: 0, available: 12 },
       { leaveType: "SICK",      total: 10, used: 0, pending: 0, available: 10 },
       { leaveType: "PRIVILEGE", total: 15, used: 0, pending: 0, available: 15 }
     ]
```

**`available = total - used - pending`**

---

### 6.2 GET /api/leaves/balances/{employeeId} — Get Employee Balances

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

```
Client
  │
  │  GET http://localhost:8080/api/leaves/balances/{employeeId}
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER"
  ▼
leave-service (:8083)  [LeaveBalanceController → LeaveBalanceService.getBalances(employeeId)]
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  └─ Return 200 OK { List<LeaveBalanceResponse> } (same structure as above)
```

---

## 7. Notification Flows

> Notifications are stored in H2 in notification-service. They are written when RabbitMQ events arrive. These REST endpoints query that log.

### 7.1 GET /api/notifications/me — Get My Notifications

**Who can call:** Any authenticated user

**Headers:** `Authorization: Bearer <token>`

```
Client
  │
  │  GET http://localhost:8080/api/notifications/me
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Id = userId
  │  Route: /api/notifications/** → lb://notification-service
  ▼
notification-service (:8084)  [NotificationController → NotificationService]
  │
  └─ NotificationLogRepository
       .findByRecipientIdOrderByReceivedAtDesc(userId)
     Return 200 OK { List<NotificationLog> }
```

---

### 7.2 GET /api/notifications — Get All Notifications

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

```
Client
  │
  │  GET http://localhost:8080/api/notifications?page=0&size=20
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER"
  ▼
notification-service (:8084)  [NotificationController]
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  └─ NotificationLogRepository.findAll(pageable)
     Sorted by receivedAt DESC
     Return 200 OK { Page<NotificationLog> }
```

---

### 7.3 GET /api/notifications/employee/{id} — Get Employee Notifications

**Who can call:** MANAGER only

**Headers:** `Authorization: Bearer <manager-token>`

```
Client
  │
  │  GET http://localhost:8080/api/notifications/employee/{id}
  ▼
API Gateway (:8080)
  │  JWT validated → X-User-Role = "MANAGER"
  ▼
notification-service (:8084)  [NotificationController]
  │
  ├─ Check X-User-Role == "MANAGER"
  │   └─ Not MANAGER → 403 Forbidden
  │
  └─ NotificationLogRepository
       .findByRecipientIdOrderByReceivedAtDesc(id)
     Return 200 OK { List<NotificationLog> }
```

---

## 8. Async Event Flows — RabbitMQ

All events flow through a single **DirectExchange** named `lms.direct`. Each event has a routing key that directs it to the correct durable queue.

### 8.1 Signup → Employee Creation → Leave Balance Initialization

This is the longest async chain, triggered every time a new user registers.

```
[TRIGGER] POST /api/auth/signup
  │
  │  auth-service publishes:
  ▼
Exchange: lms.direct
Routing Key: user.registered
Queue: user.registered.queue
  │
  │  employee-service listens (UserRegisteredListener)
  ▼
employee-service:
  ├─ Creates Employee record (same UUID as User)
  └─ Publishes EmployeeCreatedEvent:
       Exchange: lms.direct
       Routing Key: employee.created
       Queue: employee.created.queue
       (Retry: 3 attempts × 500ms on failure)
  │
  │  leave-service listens (EmployeeEventListener)
  ▼
leave-service:
  └─ initializeBalances(employeeId, year):
       INSERT leave_balances (CASUAL, 12)
       INSERT leave_balances (SICK, 10)
       INSERT leave_balances (PRIVILEGE, 15)
       (Idempotent — skips if record exists)
       RabbitMQ retry: up to 3 attempts on exception
```

**Total chain depth:** 3 services, 2 async hops, fully decoupled.

---

### 8.2 Manual Employee Creation → Leave Balance Initialization

Triggered when a manager creates an employee directly via the REST API (without signup).

```
[TRIGGER] POST /api/employees (MANAGER)
  │
  │  employee-service publishes (EmployeeEventPublisher):
  ▼
Exchange: lms.direct
Routing Key: employee.created
Queue: employee.created.queue
(Resilience4j Retry: 3 attempts × 500ms)
  │
  │  leave-service listens (EmployeeEventListener)
  ▼
leave-service:
  └─ initializeBalances(employeeId, year)
       CASUAL → 12, SICK → 10, PRIVILEGE → 15
```

---

### 8.3 Leave Applied → Notification

```
[TRIGGER] POST /api/leaves (EMPLOYEE applies for leave)
  │
  │  leave-service publishes:
  ▼
Exchange: lms.direct
Routing Key: notification.send
Queue: notification.queue

NotificationEvent {
  recipientId:    employeeId
  recipientEmail: employee's email
  subject:        "Leave Application Submitted"
  message:        "{leaveType} leave from {start} to {end} is PENDING"
  type:           "LEAVE_APPLIED"
}
  │
  │  notification-service listens (NotificationListener → NotificationService)
  ▼
notification-service:
  └─ Save NotificationLog { processed=true }
     (Retry on failure: 3 attempts)
```

---

### 8.4 Leave Approved → Notification

```
[TRIGGER] PUT /api/leaves/{id}/approve (MANAGER approves)
  │
  │  leave-service publishes:
  ▼
NotificationEvent {
  recipientId:    employeeId (the applicant)
  subject:        "Leave Application Approved"
  message:        "{leaveType} leave from {start} to {end} APPROVED. {managerComment}"
  type:           "LEAVE_APPROVED"
}
  │
  ▼
notification-service → NotificationLog saved
```

---

### 8.5 Leave Rejected → Notification

```
[TRIGGER] PUT /api/leaves/{id}/reject (MANAGER rejects)
  │
  │  leave-service publishes:
  ▼
NotificationEvent {
  recipientId:    employeeId
  subject:        "Leave Application Rejected"
  message:        "{leaveType} leave from {start} to {end} REJECTED. {managerComment}"
  type:           "LEAVE_REJECTED"
}
  │
  ▼
notification-service → NotificationLog saved
```

---

### 8.6 Leave Cancelled → Notification

```
[TRIGGER] PUT /api/leaves/{id}/cancel (EMPLOYEE cancels)
  │
  │  leave-service publishes:
  ▼
NotificationEvent {
  recipientId:    employeeId
  subject:        "Leave Application Cancelled"
  message:        "{leaveType} leave from {start} to {end} CANCELLED"
  type:           "LEAVE_CANCELLED"
}
  │
  ▼
notification-service → NotificationLog saved
```

---

## 9. Pre-Seeded Test Data

Both `auth-service` and `employee-service` seed the same 5 users on first startup (DataSeeder). All use password `password123`.

| UUID (shared) | Email | Role | Department | Manager |
|---|---|---|---|---|
| e1a2b3c4-0001-0001-0001-000000000001 | alice@company.com | MANAGER | Engineering | — |
| e1a2b3c4-0001-0001-0001-000000000002 | bob@company.com | MANAGER | Operations | — |
| e1a2b3c4-0001-0001-0001-000000000003 | charlie@company.com | EMPLOYEE | Engineering | Alice |
| e1a2b3c4-0001-0001-0001-000000000004 | diana@company.com | EMPLOYEE | Engineering | Alice |
| e1a2b3c4-0001-0001-0001-000000000005 | evan@company.com | EMPLOYEE | Operations | Bob |

> Employee-service DataSeeder also publishes `EmployeeCreatedEvent` for each seeded employee, which causes leave-service to initialize CASUAL/SICK/PRIVILEGE balances automatically on startup.

**Leave balance defaults per employee per year:**

| Type | Total Days | Notes |
|---|---|---|
| CASUAL | 12 | General purpose |
| SICK | 10 | Medical reasons |
| PRIVILEGE | 15 | Earned / annual leave |

---

## 10. Resilience Patterns Summary

| Service | Pattern | Where Applied | Config |
|---|---|---|---|
| leave-service | **CircuitBreaker** | Feign calls to employee-service (approve, reject, team) | 5-call window, 50% failure threshold, 10s open wait, 3s timeout |
| leave-service | **Bulkhead** (Semaphore) | getMyLeaves, getTeamPendingLeaves | Max 20 concurrent, 500ms wait |
| employee-service | **Bulkhead** (Semaphore) | getAllEmployees, getTeamMembers | Max 20 concurrent, 500ms wait |
| employee-service | **Retry** | EmployeeEventPublisher (RabbitMQ publish) | 3 attempts, 500ms backoff |
| notification-service | **Retry** (RabbitMQ) | Message consumption | 3 attempts (spring.rabbitmq.listener) |
| leave-service | **Retry** (RabbitMQ) | EmployeeCreatedEvent consumption | 3 attempts (spring.rabbitmq.listener) |

**CircuitBreaker business exception exclusions** (circuit does NOT open for these):
- `SecurityException` — manager not authorized for that employee
- `EntityNotFoundException` — employee/leave not found
- `IllegalStateException` / `IllegalArgumentException` — validation errors

These are business exceptions, not infrastructure failures. Only true network/timeout failures count toward the circuit breaker threshold.

---

## Quick Reference — All Endpoints

| Method | Path | Auth Required | Roles Allowed | Service |
|--------|------|---------------|---------------|---------|
| POST | /api/auth/signup | No | All | auth-service |
| POST | /api/auth/login | No | All | auth-service |
| GET | /api/auth/me | Yes (self-parsed) | All | auth-service |
| GET | /api/employees | Yes | MANAGER | employee-service |
| GET | /api/employees/me | Yes | All | employee-service |
| GET | /api/employees/{id} | Yes | MANAGER, EMPLOYEE (own) | employee-service |
| GET | /api/employees/team/{id} | Yes | MANAGER | employee-service |
| POST | /api/employees | Yes | MANAGER | employee-service |
| PUT | /api/employees/{id} | Yes | MANAGER | employee-service |
| POST | /api/leaves | Yes | EMPLOYEE | leave-service |
| GET | /api/leaves | Yes | All | leave-service |
| GET | /api/leaves/{id} | Yes | MANAGER, EMPLOYEE (own) | leave-service |
| PUT | /api/leaves/{id}/cancel | Yes | EMPLOYEE (own) | leave-service |
| PUT | /api/leaves/{id}/approve | Yes | MANAGER | leave-service |
| PUT | /api/leaves/{id}/reject | Yes | MANAGER | leave-service |
| GET | /api/leaves/team | Yes | MANAGER | leave-service |
| GET | /api/leaves/balances | Yes | All | leave-service |
| GET | /api/leaves/balances/{id} | Yes | MANAGER | leave-service |
| GET | /api/notifications/me | Yes | All | notification-service |
| GET | /api/notifications | Yes | MANAGER | notification-service |
| GET | /api/notifications/employee/{id} | Yes | MANAGER | notification-service |
