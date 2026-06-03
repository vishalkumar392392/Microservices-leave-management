# API Endpoint Documentation
## Employee Leave Management System

**Base URL:** `http://localhost:8080`  
**Auth:** All endpoints except `/api/auth/login` require `Authorization: Bearer <JWT>`  
**Response format:** All responses wrapped in `ApiResponse<T>`

---

## Auth Service — `/api/auth`

### POST /api/auth/login
Login and receive a JWT token.

**Auth required:** No

**Request:**
```http
POST /api/auth/login
Content-Type: application/json

{
  "email": "alice@company.com",
  "password": "password123"
}
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Login successful",
  "data": {
    "token": "eyJhbGciOiJIUzI1NiJ9.eyJyb2xlIjoiTUFOQUdFUiIs...",
    "userId": "e1a2b3c4-0001-0001-0001-000000000001",
    "email": "alice@company.com",
    "role": "MANAGER",
    "fullName": "Alice Johnson"
  },
  "timestamp": "2026-05-22T10:00:00"
}
```

**Response 401 Unauthorized:**
```json
{
  "success": false,
  "message": "Invalid email or password",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### GET /api/auth/me
Get the currently authenticated user's profile.

**Auth required:** Any role

**Request:**
```http
GET /api/auth/me
Authorization: Bearer <token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "User retrieved",
  "data": {
    "id": "e1a2b3c4-0001-0001-0001-000000000003",
    "email": "charlie@company.com",
    "role": "EMPLOYEE",
    "fullName": "Charlie Brown",
    "active": true
  },
  "timestamp": "2026-05-22T10:00:00"
}
```

---

## Employee Service — `/api/employees`

### GET /api/employees
Get all employees (paginated).

**Auth required:** MANAGER only

**Request:**
```http
GET /api/employees?page=0&size=10
Authorization: Bearer <manager_token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Employees retrieved",
  "data": {
    "content": [
      {
        "id": "e1a2b3c4-0001-0001-0001-000000000001",
        "fullName": "Alice Johnson",
        "email": "alice@company.com",
        "role": "MANAGER",
        "department": "Engineering",
        "managerId": null,
        "joiningDate": "2020-01-01",
        "active": true
      },
      {
        "id": "e1a2b3c4-0001-0001-0001-000000000003",
        "fullName": "Charlie Brown",
        "email": "charlie@company.com",
        "role": "EMPLOYEE",
        "department": "Engineering",
        "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
        "joiningDate": "2021-03-15",
        "active": true
      }
    ],
    "totalElements": 5,
    "totalPages": 1,
    "size": 10,
    "number": 0
  },
  "timestamp": "2026-05-22T10:00:00"
}
```

**Response 403 Forbidden (Employee tries to access):**
```json
{
  "success": false,
  "message": "Access denied",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### GET /api/employees/me
Get the authenticated user's own employee profile.

**Auth required:** Any role

**Request:**
```http
GET /api/employees/me
Authorization: Bearer <token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Profile retrieved",
  "data": {
    "id": "e1a2b3c4-0001-0001-0001-000000000003",
    "fullName": "Charlie Brown",
    "email": "charlie@company.com",
    "role": "EMPLOYEE",
    "department": "Engineering",
    "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
    "joiningDate": "2021-03-15",
    "active": true
  },
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### GET /api/employees/{id}
Get employee by ID. Employees can only access their own; managers can access any.

**Auth required:** EMPLOYEE (own only) | MANAGER (any)

**Request:**
```http
GET /api/employees/e1a2b3c4-0001-0001-0001-000000000003
Authorization: Bearer <manager_token>
```

**Response 200 OK:** Same structure as `/me` above.

**Response 403:** Employee trying to access another employee's profile.

**Response 404:**
```json
{
  "success": false,
  "message": "Employee not found: <id>",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### GET /api/employees/team/{managerId}
Get all employees reporting to a specific manager.

**Auth required:** MANAGER only

**Request:**
```http
GET /api/employees/team/e1a2b3c4-0001-0001-0001-000000000001
Authorization: Bearer <manager_token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Team members retrieved",
  "data": [
    {
      "id": "e1a2b3c4-0001-0001-0001-000000000003",
      "fullName": "Charlie Brown",
      "email": "charlie@company.com",
      "role": "EMPLOYEE",
      "department": "Engineering",
      "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
      "joiningDate": "2021-03-15",
      "active": true
    },
    {
      "id": "e1a2b3c4-0001-0001-0001-000000000004",
      "fullName": "Diana Prince",
      "email": "diana@company.com",
      "role": "EMPLOYEE",
      "department": "Engineering",
      "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
      "joiningDate": "2021-06-01",
      "active": true
    }
  ],
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### POST /api/employees
Create a new employee. Publishes `EmployeeCreatedEvent` to RabbitMQ → initializes leave balances.

**Auth required:** MANAGER only

**Request:**
```http
POST /api/employees
Authorization: Bearer <manager_token>
Content-Type: application/json

{
  "fullName": "Frank Miller",
  "email": "frank@company.com",
  "role": "EMPLOYEE",
  "department": "Engineering",
  "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
  "joiningDate": "2026-01-15"
}
```

**Response 201 Created:**
```json
{
  "success": true,
  "message": "Employee created",
  "data": {
    "id": "a3f1c7b2-1234-5678-abcd-ef1234567890",
    "fullName": "Frank Miller",
    "email": "frank@company.com",
    "role": "EMPLOYEE",
    "department": "Engineering",
    "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
    "joiningDate": "2026-01-15",
    "active": true
  },
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### PUT /api/employees/{id}
Update an existing employee's details.

**Auth required:** MANAGER only

**Request:**
```http
PUT /api/employees/e1a2b3c4-0001-0001-0001-000000000003
Authorization: Bearer <manager_token>
Content-Type: application/json

{
  "department": "Product",
  "managerId": "e1a2b3c4-0001-0001-0001-000000000002"
}
```

**Response 200 OK:** Returns updated employee object (same structure as GET by ID).

---

## Leave Service — `/api/leaves`

### POST /api/leaves
Apply for leave. Only weekdays (Mon–Fri) are counted.

**Auth required:** EMPLOYEE only

**Request:**
```http
POST /api/leaves
Authorization: Bearer <employee_token>
Content-Type: application/json

{
  "leaveType": "CASUAL",
  "startDate": "2026-06-09",
  "endDate": "2026-06-13",
  "reason": "Family vacation"
}
```
> `leaveType` values: `CASUAL`, `SICK`, `PRIVILEGE`

**Response 201 Created:**
```json
{
  "success": true,
  "message": "Leave application submitted",
  "data": {
    "id": "b6272ad4-c200-4835-b943-2e882124a095",
    "employeeId": "e1a2b3c4-0001-0001-0001-000000000003",
    "leaveType": "CASUAL",
    "startDate": "2026-06-09",
    "endDate": "2026-06-13",
    "numberOfDays": 4,
    "reason": "Family vacation",
    "status": "PENDING",
    "managerId": null,
    "managerComment": null,
    "appliedAt": "2026-05-22T10:00:00",
    "actionTakenAt": null
  },
  "timestamp": "2026-05-22T10:00:00"
}
```

**Response 400 — Past date:**
```json
{
  "success": false,
  "message": "Start date cannot be in the past",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

**Response 400 — Overlap:**
```json
{
  "success": false,
  "message": "Leave application overlaps with an existing application",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

**Response 400 — Insufficient balance:**
```json
{
  "success": false,
  "message": "Insufficient leave balance. Available: 3, Requested: 5",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### GET /api/leaves
Get all leave applications for the authenticated user.

**Auth required:** Any role (returns own leaves)

**Request:**
```http
GET /api/leaves
Authorization: Bearer <token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Leave applications retrieved",
  "data": [
    {
      "id": "b6272ad4-c200-4835-b943-2e882124a095",
      "employeeId": "e1a2b3c4-0001-0001-0001-000000000003",
      "leaveType": "CASUAL",
      "startDate": "2026-06-09",
      "endDate": "2026-06-13",
      "numberOfDays": 4,
      "reason": "Family vacation",
      "status": "APPROVED",
      "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
      "managerComment": "Approved! Enjoy your vacation.",
      "appliedAt": "2026-05-22T10:00:00",
      "actionTakenAt": "2026-05-22T10:05:00"
    }
  ],
  "timestamp": "2026-05-22T10:10:00"
}
```

---

### GET /api/leaves/{id}
Get a specific leave application. Employees can only view their own; managers can view any.

**Auth required:** EMPLOYEE (own) | MANAGER (any)

**Request:**
```http
GET /api/leaves/b6272ad4-c200-4835-b943-2e882124a095
Authorization: Bearer <token>
```

**Response 200 OK:** Same structure as single item above.

**Response 404:**
```json
{
  "success": false,
  "message": "Leave application not found: <id>",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### PUT /api/leaves/{id}/cancel
Cancel a PENDING leave application. Restores `pendingDays` to balance.

**Auth required:** EMPLOYEE (own application only)

**Request:**
```http
PUT /api/leaves/b6272ad4-c200-4835-b943-2e882124a095/cancel
Authorization: Bearer <employee_token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Leave cancelled",
  "data": {
    "id": "b6272ad4-c200-4835-b943-2e882124a095",
    "status": "CANCELLED",
    "actionTakenAt": "2026-05-22T10:15:00",
    "...": "other fields"
  },
  "timestamp": "2026-05-22T10:15:00"
}
```

**Response 400 — Not PENDING:**
```json
{
  "success": false,
  "message": "Only PENDING applications can be cancelled",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### PUT /api/leaves/{id}/approve
Approve a PENDING leave. Verifies manager–employee relationship via Feign. Moves days from `pendingDays` to `usedDays`.

**Auth required:** MANAGER only

**Request:**
```http
PUT /api/leaves/b6272ad4-c200-4835-b943-2e882124a095/approve
Authorization: Bearer <manager_token>
Content-Type: application/json

{
  "comment": "Approved! Enjoy your vacation."
}
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Leave approved",
  "data": {
    "id": "b6272ad4-c200-4835-b943-2e882124a095",
    "status": "APPROVED",
    "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
    "managerComment": "Approved! Enjoy your vacation.",
    "actionTakenAt": "2026-05-22T10:05:00",
    "...": "other fields"
  },
  "timestamp": "2026-05-22T10:05:00"
}
```

**Response 403 — Not the employee's manager:**
```json
{
  "success": false,
  "message": "You are not the manager of this employee",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

**Response 503 — Employee Service down:**
```json
{
  "success": false,
  "message": "Employee service unavailable. Cannot verify manager relationship.",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### PUT /api/leaves/{id}/reject
Reject a PENDING leave. Restores `pendingDays` fully.

**Auth required:** MANAGER only

**Request:**
```http
PUT /api/leaves/b6272ad4-c200-4835-b943-2e882124a095/reject
Authorization: Bearer <manager_token>
Content-Type: application/json

{
  "comment": "Team deadline conflicts with this period."
}
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Leave rejected",
  "data": {
    "id": "b6272ad4-c200-4835-b943-2e882124a095",
    "status": "REJECTED",
    "managerId": "e1a2b3c4-0001-0001-0001-000000000001",
    "managerComment": "Team deadline conflicts with this period.",
    "actionTakenAt": "2026-05-22T10:05:00",
    "...": "other fields"
  },
  "timestamp": "2026-05-22T10:05:00"
}
```

---

### GET /api/leaves/team
Get all PENDING leave requests for the authenticated manager's team.

**Auth required:** MANAGER only

**Request:**
```http
GET /api/leaves/team
Authorization: Bearer <manager_token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Team pending leaves retrieved",
  "data": [
    {
      "id": "b6272ad4-c200-4835-b943-2e882124a095",
      "employeeId": "e1a2b3c4-0001-0001-0001-000000000003",
      "leaveType": "CASUAL",
      "startDate": "2026-06-09",
      "endDate": "2026-06-13",
      "numberOfDays": 4,
      "reason": "Family vacation",
      "status": "PENDING",
      "managerId": null,
      "managerComment": null,
      "appliedAt": "2026-05-22T10:00:00",
      "actionTakenAt": null
    }
  ],
  "timestamp": "2026-05-22T10:00:00"
}
```

---

## Leave Service — `/api/leaves/balances`

### GET /api/leaves/balances
Get leave balances for the authenticated employee (current year).

**Auth required:** Any role

**Request:**
```http
GET /api/leaves/balances
Authorization: Bearer <employee_token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Balances retrieved",
  "data": [
    {
      "leaveType": "CASUAL",
      "year": 2026,
      "totalDays": 12,
      "usedDays": 4,
      "pendingDays": 0,
      "availableDays": 8
    },
    {
      "leaveType": "SICK",
      "year": 2026,
      "totalDays": 10,
      "usedDays": 0,
      "pendingDays": 0,
      "availableDays": 10
    },
    {
      "leaveType": "PRIVILEGE",
      "year": 2026,
      "totalDays": 15,
      "usedDays": 0,
      "pendingDays": 0,
      "availableDays": 15
    }
  ],
  "timestamp": "2026-05-22T10:00:00"
}
```

> `availableDays = totalDays - usedDays - pendingDays`

---

### GET /api/leaves/balances/{employeeId}
Get leave balances for a specific employee.

**Auth required:** MANAGER only

**Request:**
```http
GET /api/leaves/balances/e1a2b3c4-0001-0001-0001-000000000003
Authorization: Bearer <manager_token>
```

**Response 200 OK:** Same structure as above.

---

## Notification Service — `/api/notifications`

### GET /api/notifications/me
Get notification logs for the authenticated user.

**Auth required:** Any role

**Request:**
```http
GET /api/notifications/me
Authorization: Bearer <employee_token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "Notifications retrieved",
  "data": [
    {
      "id": "8f365c02-e93d-4350-942e-31ed668bcf4d",
      "recipientId": "e1a2b3c4-0001-0001-0001-000000000003",
      "recipientEmail": "",
      "subject": "Leave Approved",
      "message": "Your CASUAL leave from 2026-06-09 to 2026-06-13 has been approved. Comment: Approved! Enjoy your vacation.",
      "type": "LEAVE_APPROVED",
      "receivedAt": "2026-05-22T10:05:00",
      "processed": true
    },
    {
      "id": "2a361235-2332-49d0-a35d-0ae64b2853ed",
      "recipientId": "e1a2b3c4-0001-0001-0001-000000000003",
      "recipientEmail": "",
      "subject": "Leave Application Submitted",
      "message": "Your CASUAL leave from 2026-06-09 to 2026-06-13 has been submitted and is pending approval.",
      "type": "LEAVE_APPLIED",
      "receivedAt": "2026-05-22T10:00:00",
      "processed": true
    }
  ],
  "timestamp": "2026-05-22T10:10:00"
}
```

> Notification `type` values: `LEAVE_APPLIED`, `LEAVE_APPROVED`, `LEAVE_REJECTED`, `LEAVE_CANCELLED`

---

### GET /api/notifications
Get all notification logs (paginated).

**Auth required:** MANAGER only

**Request:**
```http
GET /api/notifications?page=0&size=20
Authorization: Bearer <manager_token>
```

**Response 200 OK:**
```json
{
  "success": true,
  "message": "All notifications retrieved",
  "data": {
    "content": [ { "...notification object..." } ],
    "totalElements": 6,
    "totalPages": 1,
    "size": 20,
    "number": 0
  },
  "timestamp": "2026-05-22T10:00:00"
}
```

---

### GET /api/notifications/employee/{id}
Get notification logs for a specific employee.

**Auth required:** MANAGER only

**Request:**
```http
GET /api/notifications/employee/e1a2b3c4-0001-0001-0001-000000000003
Authorization: Bearer <manager_token>
```

**Response 200 OK:** Same structure as `/me` (list, not paginated).

---

## H2 Database Console Access

Each service exposes an H2 in-memory database console. Access these **directly on each service's port** — they are not routed through the API Gateway.

| Service | Console URL | JDBC URL |
|---|---|---|
| **Auth** | `http://localhost:8081/h2-console` | `jdbc:h2:mem:authdb` |
| **Employee** | `http://localhost:8082/h2-console` | `jdbc:h2:mem:employeedb` |
| **Leave** | `http://localhost:8083/h2-console` | `jdbc:h2:mem:leavedb` |
| **Notification** | `http://localhost:8084/h2-console` | `jdbc:h2:mem:notificationdb` |

**Login credentials (same for all services):**

| Field | Value |
|---|---|
| Driver Class | `org.h2.Driver` |
| Username | `sa` |
| Password | *(leave blank)* |

> **Note:** Databases are in-memory (`mem:`). All data is lost on service restart.

---

## Common Error Responses

### 401 Unauthorized — Missing or invalid JWT
```json
(empty body — returned directly by API Gateway filter)
HTTP 401
```

### 403 Forbidden — Insufficient role
```json
{
  "success": false,
  "message": "Access denied",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

### 404 Not Found
```json
{
  "success": false,
  "message": "Employee not found: <id>",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

### 500 Internal Server Error
```json
{
  "success": false,
  "message": "Internal server error: <detail>",
  "data": null,
  "timestamp": "2026-05-22T10:00:00"
}
```

---

## Quick Reference — All Endpoints

| Method | Path | Role | Description |
|--------|------|------|-------------|
| POST | /api/auth/login | Public | Login, receive JWT |
| GET | /api/auth/me | Any | Current user info |
| GET | /api/employees | MANAGER | All employees (paginated) |
| GET | /api/employees/me | Any | Own profile |
| GET | /api/employees/{id} | EMPLOYEE(own)/MANAGER | Employee by ID |
| GET | /api/employees/team/{managerId} | MANAGER | Team members |
| POST | /api/employees | MANAGER | Create employee |
| PUT | /api/employees/{id} | MANAGER | Update employee |
| POST | /api/leaves | EMPLOYEE | Apply for leave |
| GET | /api/leaves | Any | Own leave history |
| GET | /api/leaves/{id} | EMPLOYEE(own)/MANAGER | Leave by ID |
| PUT | /api/leaves/{id}/cancel | EMPLOYEE | Cancel PENDING leave |
| PUT | /api/leaves/{id}/approve | MANAGER | Approve leave |
| PUT | /api/leaves/{id}/reject | MANAGER | Reject leave |
| GET | /api/leaves/team | MANAGER | Team's PENDING leaves |
| GET | /api/leaves/balances | Any | Own balances |
| GET | /api/leaves/balances/{employeeId} | MANAGER | Employee balances |
| GET | /api/notifications/me | Any | Own notifications |
| GET | /api/notifications | MANAGER | All notifications (paginated) |
| GET | /api/notifications/employee/{id} | MANAGER | Employee notifications |
