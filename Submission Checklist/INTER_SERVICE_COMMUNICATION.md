# Inter-Service Communication Writeup

**Project:** Employee Leave Management System  
**Architecture:** Java Spring Boot Microservices  
**Author:** Vishal Palla  
**Date:** 2026-05-23

---

## Table of Contents

1. [Overview](#1-overview)
2. [Communication Patterns Used](#2-communication-patterns-used)
3. [Synchronous Communication — OpenFeign](#3-synchronous-communication--openfeign)
4. [Asynchronous Communication — RabbitMQ](#4-asynchronous-communication--rabbitmq)
5. [RabbitMQ Topology](#5-rabbitmq-topology)
6. [Full Event Chain Diagram](#6-full-event-chain-diagram)
7. [Service Discovery — Eureka](#7-service-discovery--eureka)
8. [Security Context Propagation — Gateway Headers](#8-security-context-propagation--gateway-headers)
9. [Fault Tolerance](#9-fault-tolerance)
10. [Assumptions](#10-assumptions)

---

## 1. Overview

The Leave Management System uses **two distinct communication patterns** between services, chosen intentionally based on the nature of each interaction:

| Pattern | Technology | Used When |
|---------|-----------|-----------|
| Synchronous (Request-Reply) | Spring Cloud OpenFeign | Real-time answer required to continue the request |
| Asynchronous (Event-Driven) | RabbitMQ (AMQP) | Fire-and-forget; downstream services react independently |

The guiding principle: **sync only when the caller cannot proceed without the answer; async everywhere else.**

---

## 2. Communication Patterns Used

```
┌────────────┐        ┌──────────────────┐        ┌──────────────┐       ┌──────────────────┐
│ API Gateway│        │  Auth Service    │        │ Employee Svc │       │  Leave Service   │
│  :8080     │        │    :8081         │        │   :8082      │       │    :8083         │
└─────┬──────┘        └────────┬─────────┘        └──────┬───────┘       └────────┬─────────┘
      │                        │                         │                         │
      │  JWT validated          │                         │                         │
      │  Headers injected       │ UserRegisteredEvent     │                         │
      │──────────────────────►  │ ──────────────────────► │  EmployeeCreatedEvent   │
      │                        │  (RabbitMQ async)        │ ──────────────────────► │
      │                        │                         │  (RabbitMQ async)        │
      │                        │                         │                         │  NotificationEvent
      │                        │                         │                         │ ──────────────────►
      │                        │                         │                         │  (RabbitMQ async)
      │                        │                         │                         │
      │  approve leave?         │                         │◄────────────────────────│
      │                        │                         │  OpenFeign (SYNC)        │
      │                        │                         │  "is this the manager?"  │
```

---

## 3. Synchronous Communication — OpenFeign

### Where it is used

**Leave Service → Employee Service** is the only synchronous inter-service call in the system. It happens when a manager tries to approve or reject a leave request.

### Why synchronous here?

When a manager calls `PUT /api/leaves/{id}/approve`, the Leave Service must **verify that the requesting user is actually the employee's assigned manager** before changing any state. This cannot be done asynchronously — the approval must either proceed or be denied in the same HTTP response. There is no way to "try later."

### How it works

```
Manager: PUT /api/leaves/{id}/approve
              │
              ▼
         Leave Service
              │
              │  @CircuitBreaker wraps this call
              ▼
         EmployeeClient (Feign)
              │
              │  lb://EMPLOYEE-SERVICE  ←── Eureka resolves this to actual IP:port
              ▼
         Employee Service: GET /api/employees/{employeeId}
              │  Returns Employee { id, managerId, role, ... }
              ▼
         Leave Service checks: employee.managerId == X-User-Id (manager's UUID)
              │
         ✓ match → approve leave, update balance, publish NotificationEvent
         ✗ mismatch → throw SecurityException → 403 Forbidden
```

### Feign Client Definition

```java
@FeignClient(name = "employee-service", fallback = EmployeeClientFallback.class)
public interface EmployeeClient {

    @GetMapping("/api/employees/{id}")
    EmployeeResponse getEmployee(
        @PathVariable String id,
        @RequestHeader("X-User-Id") String userId,
        @RequestHeader("X-User-Role") String userRole
    );
}
```

- `name = "employee-service"` matches the `spring.application.name` registered in Eureka — Feign resolves the hostname dynamically via service discovery, never hardcodes an IP.
- The `X-User-Id` and `X-User-Role` headers are forwarded so Employee Service can perform its own authorization check on who is requesting the employee record.

### Circuit Breaker — Guarding the Feign call

```java
@CircuitBreaker(name = "employee-service", fallbackMethod = "approveLeaveServiceUnavailable")
@Transactional
public LeaveApplicationResponse approveLeave(String id, ApprovalRequest req, String managerId) {
    // ... calls employeeClient.getEmployee() inside ...
}
```

If Employee Service is down or timing out, the circuit breaker:
- Opens after ≥50% failure rate over the last 5 calls
- Stops all Feign calls for 10 seconds (OPEN state) — callers immediately receive an error without waiting
- Probes with 3 test calls after 10s (HALF-OPEN) — if they succeed, returns to CLOSED

The fallback re-throws business exceptions (`SecurityException`, `EntityNotFoundException`) so they are not swallowed:

```java
private LeaveApplicationResponse approveLeaveServiceUnavailable(
        String id, ApprovalRequest req, String managerId, Throwable t) {
    if (t instanceof SecurityException se) throw se;         // business rule — re-throw
    if (t instanceof EntityNotFoundException e) throw e;
    if (t instanceof IllegalStateException e) throw e;
    throw new RuntimeException("Employee Service is currently unavailable. Try again later.");
}
```

**Why re-throw?** Without this, a `SecurityException` (wrong manager) would be caught by the fallback and returned as a 500 "service unavailable" — hiding the real reason. Business exceptions must escape the fallback unchanged.

---

## 4. Asynchronous Communication — RabbitMQ

All other inter-service communication is **event-driven via RabbitMQ**. Publishers fire an event and continue immediately; consumers process it independently. There is no coupling — neither side needs to know if the other is online at that moment (RabbitMQ queues act as durable buffers).

### Event 1 — `UserRegisteredEvent` (Auth → Employee)

**Trigger:** Manager calls `POST /api/auth/signup` to register a new user.  
**Publisher:** Auth Service  
**Consumer:** Employee Service (`UserRegisteredListener`)

```
Auth Service
  │  signup() validates email uniqueness, hashes password, saves User
  │  publishes UserRegisteredEvent to lms.direct exchange
  │  routing key: user.registered
  │  returns JWT immediately (no waiting for Employee Service)
  │
  ▼  [RabbitMQ: user.registered.queue]
  │
Employee Service — UserRegisteredListener
  │  @RabbitListener(queues = "user.registered.queue")
  │  idempotency check: if (employeeRepository.existsById(userId)) return;
  │  creates Employee record (same UUID as the Auth User)
  │  sets department, managerId, joiningDate from event payload
  │  publishes EmployeeCreatedEvent (triggers leave balance initialization)
```

**Payload — `UserRegisteredEvent`:**
```json
{
  "userId": "uuid-of-new-user",
  "email": "newuser@company.com",
  "fullName": "New User",
  "role": "EMPLOYEE",
  "department": "Engineering",
  "managerId": "uuid-of-manager",
  "joiningDate": "2026-05-23",
  "year": 2026
}
```

---

### Event 2 — `EmployeeCreatedEvent` (Employee → Leave)

**Trigger:** A new employee record is created — either from the signup flow (via `UserRegisteredEvent`) or directly via `POST /api/employees` (manager creates employee manually).  
**Publisher:** `EmployeeEventPublisher` (a dedicated Spring component)  
**Consumer:** Leave Service (`EmployeeEventListener`)

```
Employee Service
  │  Employee saved to DB
  │  EmployeeEventPublisher.publishEmployeeCreated(event)
  │    → @Retry wraps this call (3 attempts, 500ms apart)
  │  routing key: employee.created
  │
  ▼  [RabbitMQ: employee.created.queue]
  │
Leave Service — EmployeeEventListener
  │  @RabbitListener(queues = "employee.created.queue")
  │  creates 3 LeaveBalance rows for year = event.year:
  │    CASUAL    → totalDays = 12
  │    SICK      → totalDays = 10
  │    PRIVILEGE → totalDays = 15
```

**Payload — `EmployeeCreatedEvent`:**
```json
{
  "employeeId": "uuid",
  "email": "employee@company.com",
  "year": 2026
}
```

Why `EmployeeEventPublisher` is a **separate bean**: Resilience4j `@Retry` works through Spring AOP proxies. If the method and its caller are in the same class, the proxy is bypassed (self-invocation). By extracting publish logic into a dedicated `@Component`, the retry annotation is properly intercepted. This also ensures retries only wrap the RabbitMQ send — not the DB save.

---

### Event 3 — `NotificationEvent` (Leave → Notification)

**Trigger:** Any leave state change — applied, approved, rejected, or cancelled.  
**Publisher:** Leave Service (`LeaveApplicationService`)  
**Consumer:** Notification Service (`NotificationListener`)

```
Leave Service
  │  apply / approve / reject / cancel operation completes
  │  publishes NotificationEvent to lms.direct exchange
  │  routing key: notification.send
  │
  ▼  [RabbitMQ: notification.queue]
  │
Notification Service — NotificationListener
  │  @RabbitListener(queues = "notification.queue")
  │  logs to SLF4J
  │  saves NotificationLog row to H2 database
  │
  ▼
Employee reads: GET /api/notifications/me   → returns their notification history
```

**Notification types published:**

| Event | Type | Recipient |
|-------|------|-----------|
| Leave applied | `LEAVE_APPLIED` | Employee + Manager |
| Leave approved | `LEAVE_APPROVED` | Employee |
| Leave rejected | `LEAVE_REJECTED` | Employee |
| Leave cancelled | `LEAVE_CANCELLED` | Manager |

**Payload — `NotificationEvent`:**
```json
{
  "recipientId": "uuid-of-recipient",
  "recipientEmail": "recipient@company.com",
  "subject": "Leave Request Approved",
  "message": "Your Casual Leave from 2026-06-01 to 2026-06-05 has been approved.",
  "type": "LEAVE_APPROVED",
  "timestamp": "2026-05-23T10:30:00"
}
```

---

## 5. RabbitMQ Topology

```
Exchange: lms.direct   (type=direct, durable=true)
    │
    ├── Routing Key: user.registered
    │       └──► Queue: user.registered.queue   (durable=true)
    │                   Consumer: Employee Service
    │
    ├── Routing Key: employee.created
    │       └──► Queue: employee.created.queue  (durable=true)
    │                   Consumer: Leave Service
    │
    └── Routing Key: notification.send
            └──► Queue: notification.queue      (durable=true)
                        Consumer: Notification Service
```

**Why a single DirectExchange?**  
All events are point-to-point (one publisher, one consumer per event type). A DirectExchange with routing keys is the simplest correct topology for this — no fan-out needed. Using a single shared exchange keeps the configuration consistent across all services.

**Why `durable=true`?**  
If RabbitMQ restarts, durable queues survive. Messages not yet consumed are retained. This is critical for the `employee.created.queue` — if Leave Service is temporarily down while a new employee is being created, the event stays in the queue until Leave Service recovers and processes it.

**Message Serialization:**  
All messages are serialized to JSON using `Jackson2JsonMessageConverter`. Every service that connects to RabbitMQ configures this converter on its `RabbitTemplate` so both publishers and consumers speak the same format.

---

## 6. Full Event Chain Diagram

### Signup Flow (New employee onboarding via signup)

```
Client
  │
  │  POST /api/auth/signup
  ▼
API Gateway → Auth Service
  │  creates User (BCrypt password)
  │  publishes UserRegisteredEvent
  │  returns { token: "eyJ..." }   ← immediate response
  │
  │  [async]
  ▼
RabbitMQ: user.registered.queue
  │
  ▼
Employee Service — UserRegisteredListener
  │  creates Employee record
  │  publishes EmployeeCreatedEvent
  │
  │  [async]
  ▼
RabbitMQ: employee.created.queue
  │
  ▼
Leave Service — EmployeeEventListener
     initializes 3 leave balances (CASUAL=12, SICK=10, PRIVILEGE=15)
```

The entire chain completes asynchronously within ~300ms under normal load. The client receives the JWT immediately without waiting for leave balances to be initialized.

---

### Leave Approval Flow (Sync + Async combined)

```
Manager
  │
  │  PUT /api/leaves/{id}/approve
  ▼
API Gateway → Leave Service
  │
  │  [SYNC — blocks until response]
  │  OpenFeign: GET /api/employees/{employeeId}
  ▼
Employee Service
  │  returns Employee { managerId: "...", ... }
  │
  ▼
Leave Service
  │  verifies employee.managerId == requesting manager's UUID
  │  updates LeaveApplication status → APPROVED
  │  deducts leave balance (usedDays += numberOfDays)
  │
  │  [ASYNC — fire and forget]
  │  publishes NotificationEvent (LEAVE_APPROVED)
  ▼
RabbitMQ: notification.queue
  │
  ▼
Notification Service — saves NotificationLog
  │
  ▼
Employee polls: GET /api/notifications/me → sees "Leave Approved"
```

---

## 7. Service Discovery — Eureka

All 5 business services register with **Netflix Eureka Server** at startup:

```properties
eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true
```

**How Feign uses Eureka:**  
When Leave Service creates a Feign call to `lb://EMPLOYEE-SERVICE`, Spring Cloud LoadBalancer queries Eureka's registry for all healthy instances of `EMPLOYEE-SERVICE`, picks one (round-robin by default), and resolves it to an actual `host:port`. The calling service never hardcodes an IP — it only knows the logical service name.

```
Leave Service Feign call:  lb://EMPLOYEE-SERVICE/api/employees/{id}
                                │
                        Eureka Registry lookup
                                │
                     EMPLOYEE-SERVICE → 172.18.0.5:8082
                                │
                        HTTP GET http://172.18.0.5:8082/api/employees/{id}
```

This means if Employee Service is scaled to multiple instances, Feign automatically load-balances across them with no configuration change.

---

## 8. Security Context Propagation — Gateway Headers

The API Gateway is the **single point of JWT validation**. Once validated, it extracts claims and injects them as HTTP headers before routing to the downstream service:

```
Client request:
  Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...

API Gateway JwtAuthenticationFilter:
  1. Skips /api/auth/** (public endpoints)
  2. Validates JWT signature (HS256) and expiry using shared jwt.secret
  3. Extracts claims: sub (userId), role, email
  4. Mutates the outgoing request:
     X-User-Id:    e1a2b3c4-0001-0001-0001-000000000001
     X-User-Role:  MANAGER
     X-User-Email: alice@company.com
  5. Routes to downstream service

Downstream service (Employee / Leave / Notification):
  @RequestHeader("X-User-Id")   String userId
  @RequestHeader("X-User-Role") String role
  // No JWT library needed — trust the headers injected by Gateway
```

This design means:
- JWT validation logic exists in exactly **one place** (Gateway)
- Business services are decoupled from auth libraries and the JWT secret
- If the token is invalid or expired, the Gateway returns 401 before the request reaches any service

When the Feign client (Leave → Employee) makes a call, it **forwards the same headers** explicitly so Employee Service can still perform its own authorization:

```java
EmployeeResponse getEmployee(
    @PathVariable String id,
    @RequestHeader("X-User-Id") String userId,       // forwarded from incoming request
    @RequestHeader("X-User-Role") String userRole    // forwarded from incoming request
);
```

---

## 9. Fault Tolerance

### Circuit Breaker — Leave → Employee (Feign)

| Setting | Value | Purpose |
|---------|-------|---------|
| `sliding-window-size` | 5 | Track last 5 calls |
| `failure-rate-threshold` | 50% | Open if ≥3 of 5 calls fail |
| `wait-duration-in-open-state` | 10s | Stay OPEN before probing |
| `permitted-number-of-calls-in-half-open-state` | 3 | Test calls in HALF-OPEN |
| `timeout-duration` (TimeLimiter) | 3s | Feign call times out after 3s |
| `ignore-exceptions` | SecurityException, EntityNotFoundException, IllegalStateException, IllegalArgumentException | Business errors — do NOT count as CB failures |

### Retry — Employee Service RabbitMQ publish

`@Retry(name = "rabbitmq-publish")` on `EmployeeEventPublisher`:
- Max attempts: **3**
- Wait between retries: **500ms**
- Retries only the `rabbitTemplate.convertAndSend()` call, not the DB save
- Fallback: logs error after all retries exhausted — the employee record is still created even if the event fails to publish

### Bulkhead — Concurrent call limiting

`@Bulkhead(type = SEMAPHORE)` on read endpoints:

| Instance | Max Concurrent Calls | Max Wait |
|----------|---------------------|----------|
| `employee-read` (Employee Service) | 20 | 500ms |
| `leave-read` (Leave Service) | 20 | 500ms |

Callers beyond the limit wait up to 500ms; if a slot does not free up, they receive `BulkheadFullException`.

### RabbitMQ Listener Retry (Spring AMQP level)

```properties
spring.rabbitmq.listener.simple.retry.enabled=true
spring.rabbitmq.listener.simple.retry.max-attempts=3
```

This is separate from Resilience4j `@Retry`. If a `@RabbitListener` throws an exception while processing a message, Spring AMQP retries the same message delivery up to 3 times before sending it to the dead-letter queue (if configured) or discarding it.

---

## 10. Assumptions

The following design decisions and assumptions were made during implementation:

### A. Shared User Identity (Auth ↔ Employee)

**Assumption:** The UUID generated by Auth Service when a user is created is reused as the Employee ID in Employee Service.

**Reason:** There is no centralized user identity service. Sharing the UUID as the primary key across both services avoids a lookup layer. The same UUID appears in JWT claims (`sub`) and in leave applications (`employeeId`), enabling any service to identify a user without cross-service calls.

**Implication:** If Auth Service and Employee Service are out of sync (e.g., Employee Service is down when a user is created), the Employee record may be missing. The idempotency check in `UserRegisteredListener` (`existsById`) prevents duplicate creation if the event is replayed.

---

### B. Notification Delivery is In-App Polling, Not Push

**Assumption:** "Notification" means storing a log entry that the employee can fetch via `GET /api/notifications/me`. There is no email, SMS, or WebSocket push.

**Reason:** The assignment specification states "log notification" — no real email/SMS integration is required. Building an actual email or push system is out of scope for this backend assignment.

**Implication:** The employee does not receive a real-time alert. They must actively check their notification inbox. A production system would layer an email sender or WebSocket push on top of the same event-driven architecture without changing the Leave or Notification Service contracts.

---

### C. No Distributed Transaction — Eventual Consistency

**Assumption:** Leave approval is modeled as a local transaction (update DB + publish event) without a saga or two-phase commit. If the RabbitMQ publish fails after the DB update, the notification may be lost.

**Reason:** Implementing the Outbox Pattern or Saga is beyond the assignment scope. The `@Retry` on `EmployeeEventPublisher` mitigates transient publish failures. For the notification event, a lost notification is acceptable — the leave state change is correctly persisted.

**Implication:** Under extreme failure (RabbitMQ permanently down after approval), the leave would be approved in the DB but the employee would not see a notification. The leave status itself is still correct and visible via `GET /api/leaves`.

---

### D. H2 In-Memory Database — No Persistence Across Restarts

**Assumption:** All data is stored in H2 in-memory databases (`ddl-auto=create-drop`). Every container restart wipes all data.

**Reason:** The assignment allows in-memory storage for MVP. Pre-seeded test data (`DataSeeder` with fixed UUIDs) ensures the system is immediately usable after every restart without manual setup.

**Implication:** Not suitable for production. Migration to PostgreSQL or MySQL would require changing only the datasource URL and dialect — no application code changes because the data access layer uses Spring Data JPA abstractions.

---

### E. Single RabbitMQ Instance — No Clustering

**Assumption:** All services connect to one RabbitMQ container running on the Docker network.

**Reason:** RabbitMQ clustering is an infrastructure concern outside the assignment scope. A single instance is sufficient to demonstrate async communication patterns.

**Implication:** RabbitMQ is a single point of failure. Services handle this with `spring.rabbitmq.listener.simple.retry.enabled=true` and `EmployeeEventPublisher @Retry`, but if RabbitMQ is offline for longer than the retry window, events are lost.

---

### F. JWT Expiry is 24 Hours — No Refresh Token

**Assumption:** JWT tokens expire after 24 hours (`jwt.expiration-ms=86400000`). There is no refresh token endpoint.

**Reason:** Refresh token implementation is beyond the scope of this assignment. For testing via Postman within a single session, 24 hours is sufficient.

**Implication:** After expiry, the user must log in again. The Gateway returns 401 on any call with an expired token.

---

### G. Manager-Employee Relationship Enforced at Approval Time Only

**Assumption:** When an employee applies for leave, they do not specify which manager will approve it. The manager-employee relationship is stored in the Employee record (`managerId` field) and verified only at the moment of approval via the synchronous Feign call.

**Reason:** Simplifies the apply flow — employees do not need to know who their manager is when applying. The relationship is centrally maintained in Employee Service.

**Implication:** If an employee's manager changes between application and approval, the new manager can approve (or the old manager cannot). This is the correct behaviour — authorization is based on the current org structure, not the structure at application time.

---

### H. Leave Balances Initialized Once Per Employee Per Year

**Assumption:** Leave balances are created when an employee record is first created (via `EmployeeCreatedEvent`). There is no automatic year-rollover or re-initialization.

**Reason:** Implementing an annual cron job to reset balances is beyond the MVP scope. The `year` field on `LeaveBalance` supports multi-year balance tracking; the initialization uses `LocalDate.now().getYear()`.

**Implication:** Employees created in year Y only have balances for year Y. A production system would need a scheduled job to create new-year balances (e.g., `@Scheduled(cron = "0 0 1 1 *")` on January 1st).

---

*End of Inter-Service Communication Writeup*
