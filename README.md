# Employee Leave Management System

A backend microservices system for managing employee leaves, built with Java Spring Boot 3.2.5, Spring Cloud 2023.0.1, RabbitMQ, and Docker.

**GitHub Repository:** [https://github.com/vishalkumar392392/Microservices-leave-management](https://github.com/vishalkumar392392/Microservices-leave-management)

---

## **> [VIDEO DEMO — Watch the full system walkthrough here](https://drive.google.com/file/d/15kzlZ-OT5hEdhBYlCYmaR0RX8vws0MBa/view?usp=share_link) <**

## **> [SUBMISSION ZIP — Download the complete project zip here](https://drive.google.com/file/d/1Y5yhv9DWhN25mFFkOI5Xbbof3nVLhRw3/view?usp=sharing) <**

---

## Architecture

| Service | Port | Description |
|---------|------|-------------|
| API Gateway | 8080 | Routes requests + JWT validation |
| Auth Service | 8081 | Login, signup + JWT generation |
| Employee Service | 8082 | Employee CRUD + RabbitMQ publisher |
| Leave Service | 8083 | Leave applications + balances |
| Notification Service | 8084 | Async notification logging |
| Eureka Server | 8761 | Service discovery |
| RabbitMQ | 5672 / 15672 | Message broker |

---

## Setup Instructions

### Prerequisites

- **Docker Desktop** — the only thing you need. Download from [docker.com/products/docker-desktop](https://www.docker.com/products/docker-desktop)
  - Includes both `docker` and `docker compose`
  - Works on Windows, macOS (Intel + Apple Silicon), and Linux
- No Java, Maven, or any other tool required

---

## How to Run with Docker Compose

There are two ways depending on whether you have the source code or just the compose file.

### Option 1 — Using Pre-built Docker Hub Images (Recommended)

No source code needed. Use the `docker-compose.yml` from the `Submission Checklist/` folder.  
All images are publicly available on Docker Hub under `vishalkumar392`.

```bash
# 1. Navigate to the folder containing the submission docker-compose.yml
cd "Submission Checklist"

# 2. Pull images from Docker Hub and start all containers
docker compose up
```

To run in the background:
```bash
docker compose up -d
```

To stop all containers:
```bash
docker compose down
```

### Option 2 — Build from Source Code

If you have the full source code and want to build the images locally:

```bash
# From the project root (where the root docker-compose.yml lives)
docker compose up --build
```

> `--build` forces Maven to compile all services inside Docker. First run takes 3–5 minutes to download dependencies. Subsequent runs are faster due to Docker layer caching.

### Startup Order & Wait Time

Docker Compose automatically starts services in the correct dependency order:

```
RabbitMQ (health check passes)
  └─► Eureka Server (health check passes)
        ├─► Auth Service
        ├─► Employee Service
        ├─► Leave Service
        ├─► Notification Service
        └─► API Gateway
```

Allow **60–90 seconds** for all services to register with Eureka and become ready.

### Verify Everything is Running

| Check | URL | Credentials |
|-------|-----|-------------|
| Eureka Dashboard — all 5 services should appear | http://localhost:8761 | — |
| RabbitMQ Management UI | http://localhost:15672 | Username: `guest` / Password: `guest` |
| API Gateway (entry point for all requests) | http://localhost:8080 | — |

---

## Environment Variables

All variables have sensible defaults built into the images. No `.env` file is needed for local testing.

| Variable | Default Value | Used By |
|----------|--------------|---------|
| `JWT_SECRET` | `mySecretKey256BitsLongForHS256Algorithm!` | API Gateway, Auth Service |
| `RABBITMQ_HOST` | `rabbitmq` | Auth, Employee, Leave, Notification |
| `RABBITMQ_USER` | `guest` | Auth, Employee, Leave, Notification |
| `RABBITMQ_PASS` | `guest` | Auth, Employee, Leave, Notification |
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` | `http://eureka-server:8761/eureka/` | All services |

To override any variable, add an `environment:` block in `docker-compose.yml`:
```yaml
environment:
  JWT_SECRET: your-custom-secret-here
```

---

## Pre-seeded Users

The system seeds the following users on every startup. No manual setup required.

| Name | Email | Password | Role |
|------|-------|----------|------|
| Alice Johnson | alice@company.com | password123 | MANAGER |
| Bob Williams | bob@company.com | password123 | MANAGER |
| Charlie Brown | charlie@company.com | password123 | EMPLOYEE (reports to Alice) |
| Diana Prince | diana@company.com | password123 | EMPLOYEE (reports to Alice) |
| Evan Rogers | evan@company.com | password123 | EMPLOYEE (reports to Bob) |

---

## API Testing Instructions

### Import Postman Collection

1. Open **Postman**
2. Click **Import**
3. Select `postman/LeaveManagement.postman_collection.json`
4. Set the environment variable: `base_url = http://localhost:8080`

### End-to-End Test Flow

Follow this sequence to test the full leave management lifecycle:

#### Step 1 — Login as Manager (Alice)
```
POST http://localhost:8080/api/auth/login
Body: { "email": "alice@company.com", "password": "password123" }
```
Copy the `token` from the response. Postman auto-saves it as `manager_token`.

#### Step 2 — Login as Employee (Charlie)
```
POST http://localhost:8080/api/auth/login
Body: { "email": "charlie@company.com", "password": "password123" }
```
Postman auto-saves it as `employee_token`.

#### Step 3 — Check Leave Balance (as Charlie)
```
GET http://localhost:8080/api/leaves/balances
Authorization: Bearer {{employee_token}}
```
Expected: CASUAL=12, SICK=10, PRIVILEGE=15 days available.

#### Step 4 — Apply for Leave (as Charlie)
```
POST http://localhost:8080/api/leaves
Authorization: Bearer {{employee_token}}
Body:
{
  "leaveType": "CASUAL",
  "startDate": "2026-06-02",
  "endDate": "2026-06-06",
  "numberOfDays": 5,
  "reason": "Family vacation"
}
```
Expected: status = `PENDING`. Copy the `id` from response → saved as `leave_id`.

#### Step 5 — Approve Leave (as Alice)
```
PUT http://localhost:8080/api/leaves/{{leave_id}}/approve
Authorization: Bearer {{manager_token}}
Body: { "comment": "Approved. Enjoy your vacation!" }
```
Expected: status = `APPROVED`.

#### Step 6 — Verify Updated Balance (as Charlie)
```
GET http://localhost:8080/api/leaves/balances
Authorization: Bearer {{employee_token}}
```
Expected: CASUAL → `usedDays = 5`, `pendingDays = 0`.

#### Step 7 — Check Notifications (as Charlie)
```
GET http://localhost:8080/api/notifications/me
Authorization: Bearer {{employee_token}}
```
Expected: 2 entries — `LEAVE_APPLIED` and `LEAVE_APPROVED`.

### Test Failure Scenarios

| Scenario | How to test | Expected response |
|----------|-------------|-------------------|
| Wrong credentials | Login with wrong password | `401 Unauthorized` |
| Expired/missing token | Call any protected endpoint without `Authorization` header | `401 Unauthorized` |
| Insufficient leave balance | Apply for more days than available | `400 Bad Request` |
| Overlapping leave | Apply for dates that overlap an existing PENDING/APPROVED leave | `400 Bad Request` |
| Wrong manager approving | Bob tries to approve Charlie's leave (Charlie reports to Alice) | `403 Forbidden` |
| Employee approving leave | Charlie tries to approve a leave | `403 Forbidden` |

### Signup a New Employee (Async Event Chain)

```
POST http://localhost:8080/api/auth/signup
Body:
{
  "email": "newuser@company.com",
  "password": "password123",
  "fullName": "New User",
  "role": "EMPLOYEE",
  "department": "Engineering",
  "managerId": "e1a2b3c4-0001-0001-0001-000000000001"
}
```
- Returns a JWT immediately
- Within ~1 second: Employee record created, leave balances initialized (CASUAL=12, SICK=10, PRIVILEGE=15)

---

## Docker Hub Images

All images are public. No login required to pull.

| Service | Image |
|---------|-------|
| Eureka Server | `vishalkumar392/lms-eureka-server:latest` |
| API Gateway | `vishalkumar392/lms-api-gateway:latest` |
| Auth Service | `vishalkumar392/lms-auth-service:latest` |
| Employee Service | `vishalkumar392/lms-employee-service:latest` |
| Leave Service | `vishalkumar392/lms-leave-service:latest` |
| Notification Service | `vishalkumar392/lms-notification-service:latest` |

---

## H2 Console (In-Memory Database Viewer)

Useful for inspecting data while containers are running.

| Service | URL | JDBC URL | Username | Password |
|---------|-----|----------|----------|----------|
| Auth | http://localhost:8081/h2-console | `jdbc:h2:mem:authdb` | `sa` | *(empty)* |
| Employee | http://localhost:8082/h2-console | `jdbc:h2:mem:employeedb` | `sa` | *(empty)* |
| Leave | http://localhost:8083/h2-console | `jdbc:h2:mem:leavedb` | `sa` | *(empty)* |
| Notification | http://localhost:8084/h2-console | `jdbc:h2:mem:notificationdb` | `sa` | *(empty)* |
