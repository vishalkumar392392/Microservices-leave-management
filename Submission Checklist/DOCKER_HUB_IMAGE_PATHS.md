# Docker Hub Image Paths

All images are publicly available on Docker Hub under the account **`vishalkumar392`**.  
No login required to pull. Simply run `docker compose up` with the provided `docker-compose.yml`.

---

## Pushed Images

| Service | Docker Hub Image | Tag |
|---------|-----------------|-----|
| Eureka Server (Service Registry) | `vishalkumar392/lms-eureka-server` | `latest` |
| API Gateway | `vishalkumar392/lms-api-gateway` | `latest` |
| Auth Service | `vishalkumar392/lms-auth-service` | `latest` |
| Employee Service | `vishalkumar392/lms-employee-service` | `latest` |
| Leave Service | `vishalkumar392/lms-leave-service` | `latest` |
| Notification Service | `vishalkumar392/lms-notification-service` | `latest` |

> **RabbitMQ** uses the official `rabbitmq:3-management` image — no custom build needed.

---

## Quick Start (Any Machine with Docker)

```bash
# 1. Download the docker-compose.yml from this submission folder
# 2. Run — images are pulled automatically from Docker Hub
docker compose up
```

All services will be up and ready in ~60 seconds.

---

## Service URLs After Startup

| Service | URL |
|---------|-----|
| API Gateway (entry point) | http://localhost:8080 |
| Auth Service | http://localhost:8081 |
| Employee Service | http://localhost:8082 |
| Leave Service | http://localhost:8083 |
| Notification Service | http://localhost:8084 |
| Eureka Dashboard | http://localhost:8761 |
| RabbitMQ Management UI | http://localhost:15672 (guest / guest) |

---

## H2 Console (In-Memory DB Viewer)

| Service | URL | JDBC URL | Username | Password |
|---------|-----|----------|----------|----------|
| Auth | http://localhost:8081/h2-console | `jdbc:h2:mem:authdb` | `sa` | *(empty)* |
| Employee | http://localhost:8082/h2-console | `jdbc:h2:mem:employeedb` | `sa` | *(empty)* |
| Leave | http://localhost:8083/h2-console | `jdbc:h2:mem:leavedb` | `sa` | *(empty)* |
| Notification | http://localhost:8084/h2-console | `jdbc:h2:mem:notificationdb` | `sa` | *(empty)* |
