<style>
@media print {
  pre, table, blockquote, img { page-break-inside: avoid; }
  h2, h3 { page-break-after: avoid; }
  body { -webkit-print-color-adjust: exact; }
}
</style>

# MICROSERVICES SPRING BOOT

> **Leave Management System — Complete Revision Notes**
> *Spring Boot 3.2.5 · Spring Cloud 2023.0.1 · Java 17*

---

<div style="page-break-before: always;"></div>

## Table of Contents

1. [System Architecture Overview](#1-system-architecture-overview)
2. [Eureka Server — Service Discovery](#2-eureka-server--service-discovery)
3. [API Gateway](#3-api-gateway)
4. [Load Balancing — Spring Cloud LoadBalancer](#4-load-balancing--spring-cloud-loadbalancer)
5. [Auth Service](#5-auth-service)
6. [Employee Service](#6-employee-service)
7. [Leave Service — Most Complex](#7-leave-service--most-complex)
8. [Notification Service](#8-notification-service)
9. [RabbitMQ with Spring Boot — Deep Dive](#9-rabbitmq-with-spring-boot--deep-dive)
10. [Circuit Breaker & Fault Tolerance (Resilience4j)](#10-circuit-breaker--fault-tolerance-resilience4j)
11. [Authentication & Authorization (JWT)](#11-authentication--authorization-jwt)
12. [OpenFeign — Synchronous Inter-Service Calls](#12-openfeign--synchronous-inter-service-calls)
13. [Docker Compose & Deployment](#13-docker-compose--deployment)
14. [Cross-Cutting Concerns](#14-cross-cutting-concerns)
15. [Centralized Logging — ELK Stack](#15-centralized-logging--elk-stack)
    - [What is Elasticsearch?](#what-is-elasticsearch)
    - [What is Logstash?](#what-is-logstash)
    - [What is Kibana?](#what-is-kibana)
    - [How They Relate](#how-elasticsearch-logstash-and-kibana-relate)
    - [Why Centralized Logging?](#why-centralized-logging)
    - [Spring Boot Integration](#spring-boot-integration)
    - [Kibana Setup & KQL Queries](#kibana-setup-first-time)
16. [Interview Important Concepts](#16-interview-important-concepts)
17. [Final Quick Revision Cheat Sheet](#17-final-quick-revision-cheat-sheet)

---

<div style="page-break-before: always;"></div>

## 1. System Architecture Overview

### What are Microservices? — Interview Definition

> **Microservices** is an **architectural style** where a large application is broken into a collection of small, independently deployable services. Each service:
> - Is responsible for a **single business capability** (Auth, Leave, Notifications, etc.)
> - Has its **own database** — services never share databases directly
> - Communicates with others via **REST APIs** (synchronous) or **message queues** (asynchronous)
> - Can be **deployed, scaled, and updated independently** without affecting other services

**Simple one-line answer for interviews:** *"Microservices break a monolith into small, independently deployable services that each own their data and talk to each other over the network."*

**Monolith vs Microservices — the table interviewers expect:**

| Aspect | Monolith | Microservices |
|--------|----------|---------------|
| **Deployment** | Entire app at once | Each service independently |
| **Scaling** | Scale the whole app | Scale only the bottleneck service |
| **Failure Impact** | One bug can crash everything | Failures are isolated to one service |
| **Tech Stack** | Single language/framework | Each service can use different tech |
| **Teams** | One large team | Small autonomous teams per service |
| **Database** | Shared database | Each service owns its own DB |
| **Codebase** | One large repo | Separate repo per service |

**Why choose Microservices?** High scalability, fault isolation, independent deployment, and team autonomy. **Trade-off:** Distributed system complexity — you get network failures, eventual consistency, and need for service discovery, circuit breakers, and centralized logging.

**In this project:** 7 containers — API Gateway, Auth, Employee, Leave, Notification, Eureka (discovery), and RabbitMQ (messaging). The 6 services form a **Leave Management System**.

---

```
Client (Postman / Browser)
         │
         ▼  :8080
  ┌──────────────────────────────────┐
  │         API Gateway              │
  │  • JWT validation (HS256)        │
  │  • Routes via Eureka discovery   │
  │  • Injects X-User-Id/Role/Email  │
  └──┬──────────┬──────────┬────────┘
     │          │          │
     ▼ :8081    ▼ :8082    ▼ :8083    ▼ :8084
  Auth Svc  Employee Svc  Leave Svc  Notification Svc
     │          │              │           ▲
     │          └──────────────┴───────────┘
     │                 Async: RabbitMQ :5672
     │          Leave ──Feign──► Employee (sync)
     │
  Eureka :8761 ← all services register here
```

### Service Port Map

| Service | Port | Role |
|---------|------|------|
| API Gateway | 8080 | Single entry point, JWT guard, routing |
| Auth Service | 8081 | Login + JWT generation, user store |
| Employee Service | 8082 | Employee CRUD, event publisher |
| Leave Service | 8083 | Leave apply/approve/reject, balance tracking |
| Notification Service | 8084 | Async notification logger |
| Eureka Server | 8761 | Service registry |
| RabbitMQ | 5672 / 15672 | Message broker + management UI |

### Communication Patterns

| Pattern | Used Between | Technology |
|---------|-------------|------------|
| **Sync** | Leave → Employee | OpenFeign + Resilience4j Circuit Breaker |
| **Async** | Employee → Leave | RabbitMQ (`employee.created` routing key) |
| **Async** | Leave → Notification | RabbitMQ (`notification.send` routing key) |
| **Async** | Auth → Employee | RabbitMQ (`user.registered` routing key) |

---

### Quick Revision — Architecture

- **7 containers** total (including RabbitMQ)
- **All clients go through the gateway on port 8080** — downstream services are never directly exposed
- **JWT validated once** at gateway; downstream services read injected headers (no JWT library needed in them)
- **Event-driven balance initialization**: employee creation triggers leave balance setup asynchronously
- **H2 in-memory DB** in every service (resets on restart; swap with PostgreSQL for production)

---

<div style="page-break-before: always;"></div>

## 2. Eureka Server — Service Discovery

### What is Service Discovery? — Interview Definition

> **Service Discovery** is the mechanism by which microservices **automatically find each other's network address** (IP + port) without hardcoding. When a service starts, it **registers** itself in a central Service Registry. When another service wants to call it, it **queries** the registry to get the live address.
>
> **Why is it needed?** In Docker/cloud environments, containers get **dynamic IPs that change on every restart**. Hardcoding IPs in config files is fragile — service discovery solves this automatically.

**Two types of Service Discovery:**

| Type | How it works | Example |
|------|-------------|---------|
| **Client-side** (used here) | The calling service queries the registry and picks an instance itself | Spring Cloud Eureka + LoadBalancer |
| **Server-side** | An external load balancer queries the registry and forwards requests | AWS ALB, NGINX |

**Netflix Eureka** is the service registry used in this project. It is part of Netflix OSS and is tightly integrated with Spring Cloud.

**Key interview points:**
- **Heartbeat mechanism** — every registered service sends heartbeats to Eureka every 30s; if heartbeats stop, Eureka removes the instance
- **Self-preservation mode** — prevents Eureka from mass-deregistering services during a network partition (disabled in dev with `enable-self-preservation=false`)
- **`register-with-eureka=false`** on the Eureka server itself — it's the registry, so it doesn't register with itself
- **`prefer-ip-address=true`** — clients register their IP address (not hostname), essential in Docker where hostnames can be unreliable

---

### Role in Architecture
Eureka is the **central service registry**. Every microservice registers itself on startup, and the API Gateway uses Eureka to discover service instances for load-balanced routing (`lb://service-name`).

### Key Dependency (`pom.xml`)

```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-netflix-eureka-server</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

Also requires the BOM in `dependencyManagement`:
```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-dependencies</artifactId>
    <version>2023.0.1</version>
    <type>pom</type>
    <scope>import</scope>
</dependency>
```

### Main Class — Key Annotation

```java
@SpringBootApplication
@EnableEurekaServer          // ← turns this app into a registry
public class EurekaServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(EurekaServerApplication.class, args);
    }
}
```

> **`@EnableEurekaServer`** — This single annotation bootstraps the Eureka registry. Without it, the app would just be a plain Spring Boot app.

### `application.properties`

```properties
server.port=8761
spring.application.name=eureka-server

eureka.instance.hostname=eureka-server

# This server should NOT register with itself
eureka.client.register-with-eureka=false
eureka.client.fetch-registry=false

# Disable self-preservation mode (useful for dev — removes "Emergency" warning)
eureka.server.enable-self-preservation=false

# Don't wait for peers to sync on startup (faster dev startup)
eureka.server.wait-time-in-ms-when-sync-empty=0

management.endpoints.web.exposure.include=health,info
```

**Why `register-with-eureka=false`?** Eureka is the registry itself — it doesn't need to register with itself. Setting these to `false` prevents the server from trying to fetch its own registry on startup (which causes startup noise).

**Why `enable-self-preservation=false`?** In production, self-preservation prevents Eureka from deregistering services if it receives fewer heartbeats than expected (to avoid cascade failures during network partitions). In dev, disable it so stale instances are evicted immediately.

### How Clients Register (all other services)

```properties
# In every downstream service:
eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true
```

And in each service's main class:
```java
@EnableDiscoveryClient   // registers with Eureka on startup
```

### Dashboard
Access at `http://localhost:8761` to see all registered service instances, their status, and metadata.

---

### Quick Revision — Eureka

| Annotation | Where | Effect |
|-----------|-------|--------|
| `@EnableEurekaServer` | Eureka main class | Activates the registry server |
| `@EnableDiscoveryClient` | All other services | Registers with Eureka, enables `lb://` routing |

- `register-with-eureka=false` + `fetch-registry=false` → only on the **server** itself
- `lb://service-name` prefix in gateway routes → Eureka-based load balancing
- `prefer-ip-address=true` → clients register their IP (needed in Docker where hostnames can be tricky)

---

<div style="page-break-before: always;"></div>

## 3. API Gateway

### What is an API Gateway? — Interview Definition

> **An API Gateway** is a **single entry point** for all client requests in a microservices system. It acts as a **reverse proxy** — it receives every request, applies cross-cutting concerns (authentication, routing, logging), and forwards the request to the appropriate downstream service.
>
> **Without a gateway:** Clients must know the address of every microservice, every service must validate JWT tokens, CORS must be set up on each service, and there is no central place for rate limiting.
>
> **With a gateway:** The client only knows one address (`:8080`). The gateway handles auth, routes traffic, and injects user identity so downstream services stay simple.

**Responsibilities of this Gateway:**

| Responsibility | How |
|---------------|-----|
| **Authentication** | `JwtAuthenticationFilter` validates token on every request |
| **Routing** | `spring.cloud.gateway.routes` maps URL paths to services via Eureka |
| **Load Balancing** | `lb://service-name` routes through Spring Cloud LoadBalancer |
| **Header Injection** | Injects `X-User-Id`, `X-User-Role`, `X-User-Email` after JWT validation |
| **Public path bypass** | `/api/auth/**` skips JWT check (login/signup are public) |

**Key interview points:**
- **Spring Cloud Gateway uses Spring WebFlux (reactive/non-blocking)** — never add `spring-boot-starter-web` (it conflicts with WebFlux)
- **`GlobalFilter`** — runs for every request through the gateway; used for JWT validation
- **`Ordered` with `getOrder() = -1`** — negative order means the auth filter runs before all other filters
- **`Mono<Void>`** — reactive return type; `chain.filter(exchange)` passes request down the pipeline
- **`request.mutate()`** — HTTP requests are immutable in WebFlux; you create a modified copy with added headers

---

### Role in Architecture
The API Gateway is the **single entry point** for all client requests. It:
1. Validates JWT tokens before forwarding any request
2. Routes traffic to downstream services via Eureka service discovery
3. Injects user identity headers (`X-User-Id`, `X-User-Role`, `X-User-Email`) so downstream services don't need to parse JWTs

### CRITICAL: Gateway Uses Reactive (WebFlux)
The gateway is built on Spring WebFlux (reactive, non-blocking). **Do NOT add `spring-boot-starter-web`** — it conflicts with WebFlux.

### Key Dependencies (`pom.xml`)

```xml
<!-- Gateway (WebFlux is included — do NOT add spring-boot-starter-web) -->
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-gateway</artifactId>
</dependency>

<!-- Eureka client for lb:// routing -->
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

<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

### Main Class

```java
@SpringBootApplication
@EnableDiscoveryClient   // registers with Eureka & enables lb:// routing
public class ApiGatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(ApiGatewayApplication.class, args);
    }
}
```

### `application.properties`

```properties
server.port=8080
spring.application.name=api-gateway

eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

# Auto-discovers services from Eureka (fallback routing)
spring.cloud.gateway.discovery.locator.enabled=true
spring.cloud.gateway.discovery.locator.lower-case-service-id=true

# Manual route definitions (override auto-discovery)
spring.cloud.gateway.routes[0].id=auth-service
spring.cloud.gateway.routes[0].uri=lb://auth-service        # lb:// = load-balanced via Eureka
spring.cloud.gateway.routes[0].predicates[0]=Path=/api/auth/**

spring.cloud.gateway.routes[1].id=employee-service
spring.cloud.gateway.routes[1].uri=lb://employee-service
spring.cloud.gateway.routes[1].predicates[0]=Path=/api/employees/**

spring.cloud.gateway.routes[2].id=leave-service
spring.cloud.gateway.routes[2].uri=lb://leave-service
spring.cloud.gateway.routes[2].predicates[0]=Path=/api/leaves/**

spring.cloud.gateway.routes[3].id=notification-service
spring.cloud.gateway.routes[3].uri=lb://notification-service
spring.cloud.gateway.routes[3].predicates[0]=Path=/api/notifications/**

jwt.secret=${JWT_SECRET:mySecretKey256BitsLongForHS256Algorithm!}

management.endpoints.web.exposure.include=health,info
```

**`lb://service-name`**: The `lb://` prefix tells Spring Cloud Gateway to resolve the hostname via Eureka and apply client-side load balancing. The service name must match `spring.application.name` of the downstream service.

### JWT Authentication Filter

This is the **core security component** of the gateway. It implements `GlobalFilter` (runs for every request) and `Ordered` (execution priority).

```java
@Component
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    @Autowired
    private JwtUtil jwtUtil;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getPath().value();

        // 1. Skip JWT check for public auth endpoints
        if (path.startsWith("/api/auth/")) {
            return chain.filter(exchange);
        }

        // 2. Require Authorization header
        if (!request.getHeaders().containsKey(HttpHeaders.AUTHORIZATION)) {
            return onError(exchange, HttpStatus.UNAUTHORIZED);
        }

        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return onError(exchange, HttpStatus.UNAUTHORIZED);
        }

        String token = authHeader.substring(7);  // strip "Bearer "

        // 3. Validate token signature + expiry
        if (!jwtUtil.isTokenValid(token)) {
            return onError(exchange, HttpStatus.UNAUTHORIZED);
        }

        // 4. Extract claims and inject as downstream headers
        String userId = jwtUtil.extractUserId(token);
        String role   = jwtUtil.extractRole(token);
        String email  = jwtUtil.extractEmail(token);

        ServerHttpRequest mutatedRequest = request.mutate()
                .header("X-User-Id", userId)
                .header("X-User-Role", role)
                .header("X-User-Email", email)
                .build();

        return chain.filter(exchange.mutate().request(mutatedRequest).build());
    }

    private Mono<Void> onError(ServerWebExchange exchange, HttpStatus status) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        return response.setComplete();
    }

    @Override
    public int getOrder() {
        return -1;  // negative = runs before all other filters
    }
}
```

**Why `Mono<Void>`?** The gateway is reactive (WebFlux). `Mono<Void>` represents an async completion signal. `chain.filter(...)` passes control to the next filter in the pipeline.

**Why `ServerWebExchange`?** In WebFlux, `ServerWebExchange` is the reactive equivalent of `HttpServletRequest` + `HttpServletResponse`. It carries both the request and response.

**Why `request.mutate()`?** HTTP requests are immutable in WebFlux. To add headers, you create a mutated copy of the request and replace it in the exchange.

### JwtUtil (Gateway)

```java
@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    private Key getSigningKey() {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);   // HMAC-SHA256 key
    }

    public Claims extractAllClaims(String token) {
        return Jwts.parserBuilder()
                .setSigningKey(getSigningKey())
                .build()
                .parseClaimsJws(token)   // also validates expiry!
                .getBody();
    }

    public boolean isTokenValid(String token) {
        try {
            extractAllClaims(token);
            return true;
        } catch (Exception e) {
            return false;   // expired, malformed, wrong signature → all caught here
        }
    }

    public String extractUserId(String token)  { return extractAllClaims(token).getSubject(); }
    public String extractRole(String token)    { return extractAllClaims(token).get("role", String.class); }
    public String extractEmail(String token)   { return extractAllClaims(token).get("email", String.class); }
}
```

---

### Quick Revision — API Gateway

| Concept | Detail |
|---------|--------|
| `GlobalFilter` | Runs on every request through the gateway |
| `Ordered` with `getOrder() = -1` | Ensures auth filter runs first |
| `Mono<Void>` | Reactive return type — async pipeline |
| `request.mutate()` | Creates immutable copy with added headers |
| `lb://service-name` | Load-balanced Eureka routing |
| Public path: `/api/auth/**` | Skips JWT check (login endpoint) |
| Injected headers | `X-User-Id`, `X-User-Role`, `X-User-Email` |

---

<div style="page-break-before: always;"></div>

## 4. Load Balancing — Spring Cloud LoadBalancer

### What is Load Balancing? — Interview Definition

> **Load Balancing** is the process of **distributing incoming requests across multiple instances** of a service so no single instance is overwhelmed. It improves throughput, fault tolerance, and availability.
>
> **Client-side load balancing** (used in this project): The **calling service itself** fetches the list of available instances from Eureka and picks one using Round Robin. No external load balancer hardware or software is needed.

**Key interview points:**
- **Default algorithm: Round Robin** — requests go to each instance in turn (1 → 2 → 3 → 1 → 2 → 3...)
- **`lb://service-name`** prefix in route URI activates load balancing in the gateway
- **Feign** uses LoadBalancer automatically when `eureka-client` is on the classpath — no extra config
- **`@LoadBalanced`** annotation is needed on `RestTemplate`/`WebClient` beans (not needed here — Feign handles it)
- **Local cache** — LoadBalancer caches instance list from Eureka, refreshed every 30s; Circuit Breaker handles failures during stale cache window

---

### What is Client-Side Load Balancing?

In traditional architectures, a **server-side load balancer** (like nginx or AWS ALB) sits in front of service instances and distributes traffic. Microservices with Spring Cloud use **client-side load balancing** instead — the calling service itself decides which instance to call, by querying Eureka for available instances and then picking one.

```
Server-side (traditional):
  Client ──► Load Balancer ──► Instance A
                           └──► Instance B

Client-side (Spring Cloud):
  Client fetches instance list from Eureka
  Client picks Instance A (round-robin)
  Client ──► Instance A directly
```

### Spring Cloud LoadBalancer — The Module

The module responsible is **`spring-cloud-starter-loadbalancer`**. In this project it arrives **transitively** — you don't declare it separately because `spring-cloud-starter-netflix-eureka-client` already pulls it in:

```xml
<!-- pom.xml — already present in every service -->
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-netflix-eureka-client</artifactId>
    <!-- transitively includes spring-cloud-starter-loadbalancer -->
</dependency>
```

If needed explicitly (e.g., without Eureka):
```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-loadbalancer</artifactId>
</dependency>
```

### How It Works — Step by Step

```
1. Service registers with Eureka:
   employee-service → registers at http://eureka-server:8761/eureka/
   with instance info: { ip: 172.17.0.5, port: 8082, status: UP }

2. API Gateway route is configured:
   spring.cloud.gateway.routes[1].uri=lb://employee-service

3. Request arrives at Gateway: GET /api/employees/me

4. Spring Cloud LoadBalancer intercepts the lb:// URI:
   └── Queries local Eureka cache for "employee-service" instances
   └── Gets list: [ 172.17.0.5:8082 ]  (only 1 instance in dev)

5. RoundRobinLoadBalancer picks an instance (index 0 → first call)

6. Gateway forwards request to: http://172.17.0.5:8082/api/employees/me

7. If 3 instances existed:
   Request 1 → 172.17.0.5:8082  (index 0)
   Request 2 → 172.17.0.6:8082  (index 1)
   Request 3 → 172.17.0.7:8082  (index 2)
   Request 4 → 172.17.0.5:8082  (wraps back to index 0)
```

### Round-Robin Algorithm

**Round Robin** is the default load balancing algorithm in Spring Cloud LoadBalancer. It works by keeping an **atomic counter** that increments with each request and uses modulo to cycle through instances.

```
instances = [A, B, C]
counter = AtomicInteger(0)

Request 1 → counter=0 → index = 0 % 3 = 0 → A
Request 2 → counter=1 → index = 1 % 3 = 1 → B
Request 3 → counter=2 → index = 2 % 3 = 2 → C
Request 4 → counter=3 → index = 3 % 3 = 0 → A  ← wraps around
```

Internally, Spring Cloud uses `RoundRobinLoadBalancer` which implements `ReactorServiceInstanceLoadBalancer`:

```java
// Spring Cloud internals (for understanding):
public class RoundRobinLoadBalancer implements ReactorServiceInstanceLoadBalancer {

    private final AtomicInteger position;   // thread-safe counter

    public Mono<Response<ServiceInstance>> choose(Request request) {
        return serviceInstanceListSupplier
            .get(request)
            .next()
            .map(serviceInstances -> processInstanceResponse(serviceInstances));
    }

    private Response<ServiceInstance> processInstanceResponse(
            List<ServiceInstance> serviceInstances) {
        if (serviceInstances.isEmpty()) {
            return new EmptyResponse();
        }
        int pos = this.position.incrementAndGet();           // atomically increment
        ServiceInstance instance =
            serviceInstances.get(Math.abs(pos) % serviceInstances.size()); // round-robin
        return new DefaultResponse(instance);
    }
}
```

### `lb://` Prefix — How Gateway Uses It

The `lb://` prefix in the route URI is what activates the load balancer:

```properties
# application.properties — gateway
# Without lb:// — static direct call (bypasses Eureka):
spring.cloud.gateway.routes[1].uri=http://employee-service:8082

# With lb:// — Eureka + RoundRobinLoadBalancer:
spring.cloud.gateway.routes[1].uri=lb://employee-service
#                                  ^^^
#                                  lb:// tells Gateway to use LoadBalancer
#                                  "employee-service" = spring.application.name of target
```

**Discovery Locator** (fallback auto-routing):
```properties
# Also enabled in gateway:
spring.cloud.gateway.discovery.locator.enabled=true
spring.cloud.gateway.discovery.locator.lower-case-service-id=true
# Auto-creates lb:// routes for ALL registered Eureka services
# e.g., /EMPLOYEE-SERVICE/** → lb://employee-service
# lower-case converts "EMPLOYEE-SERVICE" → "employee-service" in URLs
```

### Load Balancing in Feign Clients

Feign also uses Spring Cloud LoadBalancer automatically. When `@FeignClient(name = "employee-service")` is used, Feign resolves `employee-service` through the same `RoundRobinLoadBalancer`:

```java
// leave-service — EmployeeClient.java
@FeignClient(name = "employee-service",   // name resolved via Eureka + LoadBalancer
             fallback = EmployeeClientFallback.class)
public interface EmployeeClient {
    @GetMapping("/api/employees/{id}")
    ApiResponse<EmployeeResponse> getEmployee(...);
}
```

**Feign + LoadBalancer flow**:
```
LeaveService calls employeeClient.getEmployee(...)
    │
    ▼  Feign intercepts — name = "employee-service"
Spring Cloud LoadBalancer queries Eureka
    │
    ▼  Gets: [{ ip: 172.17.0.5, port: 8082 }]
RoundRobinLoadBalancer picks instance
    │
    ▼  Feign makes real HTTP call
GET http://172.17.0.5:8082/api/employees/{id}
```

### `@LoadBalanced` on RestTemplate / WebClient

If you were using `RestTemplate` or `WebClient` directly (instead of Feign/Gateway), the `@LoadBalanced` annotation enables the same behaviour:

```java
// How you would configure it (not used in this project — Feign handles it):
@Configuration
public class RestTemplateConfig {

    @Bean
    @LoadBalanced           // wraps RestTemplate with LoadBalancer interceptor
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }
}

// Usage — uses service name, not IP:
restTemplate.getForObject("http://employee-service/api/employees/{id}", ...);
//                         ^^^^^^^^^^^^^^^^^^^^^^^^
//                         @LoadBalanced intercepts this URL,
//                         resolves via Eureka, replaces with real IP
```

**In this project**, `@LoadBalanced` is not needed explicitly because:
- **API Gateway** uses `lb://` in route URI — the `ReactiveLoadBalancerClientFilter` handles it
- **Feign** integrates with LoadBalancer automatically via `spring.cloud.openfeign.circuitbreaker.enabled=true` and the eureka client on the classpath

### Reactive vs Blocking LoadBalancer

| Context | LoadBalancer Type | Used In |
|---------|-----------------|---------|
| API Gateway (WebFlux) | `ReactiveLoadBalancer` | `ReactiveLoadBalancerClientFilter` |
| Feign (blocking) | `BlockingLoadBalancerClient` | Feign interceptors |
| RestTemplate | `LoadBalancerInterceptor` | `@LoadBalanced` RestTemplate |

**Why does this matter?** The API Gateway uses Spring WebFlux (reactive/non-blocking). It can't use blocking load balancer implementations — it uses the reactive variant `ReactorLoadBalancer` which returns `Mono<Response<ServiceInstance>>`.

### Eureka Cache + Refresh

The LoadBalancer doesn't query Eureka on every single request — that would be too slow. Instead it maintains a **local cache** of service instances:

```
Eureka Server
    │  registry updates pushed/pulled periodically
    ▼
LoadBalancer Cache (per service name)
    │  refreshed every 30s by default
    ▼
RoundRobinLoadBalancer reads from cache
```

Configure cache refresh interval:
```properties
# application.properties
spring.cloud.loadbalancer.cache.ttl=30s     # default
spring.cloud.loadbalancer.cache.capacity=256
```

If a service instance goes down, the load balancer may still try it for up to 30s until the cache refreshes. The circuit breaker (Resilience4j) handles the actual failure detection.

### Load Balancing — Full Flow Diagram

```
Client: GET http://localhost:8080/api/employees/me
                │
                ▼
         API Gateway :8080
         JwtAuthenticationFilter validates token
                │
                ▼
         RoutePredicateHandlerMapping
         matches: /api/employees/** → route "employee-service"
                │
                ▼
         ReactiveLoadBalancerClientFilter
         sees URI: lb://employee-service
                │
         queries LoadBalancer cache for "employee-service"
                │  [{ ip:172.17.0.5, port:8082 }]
                │
         RoundRobinLoadBalancer: pos=1, 1%1=0 → picks 172.17.0.5:8082
                │
         replaces URI: http://172.17.0.5:8082/api/employees/me
                │
                ▼
         NettyRoutingFilter
         forwards HTTP request to 172.17.0.5:8082
                │
                ▼
         Employee Service :8082
         reads X-User-Id header, returns profile
```

---

### Quick Revision — Load Balancing

| Concept | Detail |
|---------|--------|
| Module | `spring-cloud-starter-loadbalancer` (transitive via `eureka-client`) |
| Default algorithm | **Round Robin** — `RoundRobinLoadBalancer` with `AtomicInteger` counter |
| Trigger in Gateway | `lb://service-name` prefix in route URI |
| Trigger in Feign | `@FeignClient(name = "service-name")` — automatic |
| Trigger in RestTemplate | `@LoadBalanced` annotation on the bean |
| Instance source | Eureka registry (local cache, refreshed every 30s) |
| Reactive variant | `ReactorLoadBalancer` — used in Gateway (WebFlux) |
| Blocking variant | `BlockingLoadBalancerClient` — used in Feign |

**Round robin formula**: `instance = instances.get(Math.abs(counter.incrementAndGet()) % instances.size())`

**Chain**: `lb://employee-service` → Eureka fetch → `RoundRobinLoadBalancer` picks instance → real HTTP call

---

<div style="page-break-before: always;"></div>

## 5. Auth Service

### What is JWT? What is BCrypt? — Interview Definitions

> **JWT (JSON Web Token)** is a **compact, self-contained, stateless token** used to securely transmit information between parties. It has three Base64-encoded parts separated by dots:
> - **Header** — algorithm used (`HS256`) and token type (`JWT`)
> - **Payload** — claims: `sub` (userId), `role`, `email`, `iat` (issued at), `exp` (expiry)
> - **Signature** — `HMACSHA256(base64(header) + "." + base64(payload), secret)` — proves the token wasn't tampered with

**Why JWT in microservices?** It is **stateless** — the server stores no session. Every request carries the token, and any service with the secret can validate it independently. Perfect for distributed systems.

**JWT vs Session:**

| | JWT (used here) | Session |
|-|----------------|---------|
| **Storage** | Client stores token | Server stores session |
| **Scalability** | Stateless — any server validates | Sticky sessions or shared session store needed |
| **Expiry** | Built into `exp` claim | Managed server-side |
| **Revocation** | Hard — must wait for expiry | Easy — delete session |

> **BCrypt** is a **one-way password hashing algorithm**. It is adaptive — the work factor (cost) can be increased over time to keep up with faster hardware. `BCryptPasswordEncoder.matches(raw, hash)` hashes the raw input and compares — it **never decrypts** (BCrypt is not reversible).

**Key interview points:**
- **`HS256` (HMAC-SHA256)** — symmetric; same secret signs and verifies (both Auth and Gateway share `JWT_SECRET`)
- **`RS256`** — asymmetric; private key signs, public key verifies (better for large organizations)
- **`SessionCreationPolicy.STATELESS`** — Spring Security creates no HTTP sessions; every request is self-contained
- **`@Enumerated(EnumType.STRING)`** — stores `EMPLOYEE`/`MANAGER` as strings, not integers — safer if enum order changes
- **`CommandLineRunner`** — executes `run()` method after the Spring context loads; used to seed test users on startup

---

### Role in Architecture
The Auth Service is the **trust anchor** of the system. It:
- Issues JWT tokens on successful login
- Stores users with BCrypt-hashed passwords
- Publishes `UserRegisteredEvent` to RabbitMQ when a new user signs up (so Employee Service can create the employee profile automatically)

### Key Dependencies (`pom.xml`)

```xml
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-security</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
<dependency><groupId>com.h2database</groupId><artifactId>h2</artifactId><scope>runtime</scope></dependency>
<!-- JJWT for JWT generation -->
<dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-api</artifactId><version>0.11.5</version></dependency>
<dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-impl</artifactId><version>0.11.5</version><scope>runtime</scope></dependency>
<dependency><groupId>io.jsonwebtoken</groupId><artifactId>jjwt-jackson</artifactId><version>0.11.5</version><scope>runtime</scope></dependency>
<!-- RabbitMQ — publish UserRegisteredEvent -->
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-amqp</artifactId></dependency>
<dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-netflix-eureka-client</artifactId></dependency>
<dependency><groupId>io.micrometer</groupId><artifactId>micrometer-tracing-bridge-brave</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
```

### Main Class

```java
@SpringBootApplication
@EnableDiscoveryClient
public class AuthServiceApplication { ... }
```

### `application.properties`

```properties
server.port=8081
spring.application.name=auth-service

spring.datasource.url=jdbc:h2:mem:authdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

spring.h2.console.enabled=true
spring.h2.console.path=/h2-console

spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop
spring.jpa.show-sql=false

jwt.secret=${JWT_SECRET:mySecretKey256BitsLongForHS256Algorithm!}
jwt.expiration-ms=86400000    # 24 hours in milliseconds

spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=5672
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}

eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

management.endpoints.web.exposure.include=health,info
```

**`${ENV_VAR:default}`** syntax: Spring reads from environment variable if set, otherwise uses the default value. This is how Docker Compose overrides local dev settings.

### Security Configuration

```java
@Configuration
@EnableWebSecurity      // activates Spring Security web support
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())                    // REST API — no CSRF needed
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))  // JWT = stateless
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/auth/login", "/h2-console/**", "/actuator/**").permitAll()
                .anyRequest().permitAll()   // gateway already validates JWT for other requests
            )
            .headers(headers -> headers.frameOptions(frame -> frame.disable()));  // H2 console uses iframes
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();  // BCrypt with default strength 10
    }
}
```

**Why `SessionCreationPolicy.STATELESS`?** JWT is stateless — no server-side session. Every request carries its own token. This is the foundation of microservice-friendly authentication.

### User Entity

```java
@Entity
@Table(name = "users")
public class User {
    @Id
    private UUID id;                       // Fixed UUID — SAME as Employee Service

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = false)
    private String password;               // BCrypt encoded

    @Enumerated(EnumType.STRING)           // stores "EMPLOYEE" or "MANAGER" as string
    @Column(nullable = false)
    private Role role;

    private String fullName;
    private boolean active = true;

    public enum Role { EMPLOYEE, MANAGER }
}
```

**`@Enumerated(EnumType.STRING)`** — Stores enum as its string name. Alternative is `EnumType.ORDINAL` (stores index 0,1,2...) but STRING is safer when enum values may reorder.

**`@Table(name = "users")`** — Explicitly names the table. Without this, JPA would use the class name, but `user` is a reserved keyword in many databases.

### JWT Token Generation

```java
@Service
public class JwtService {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration-ms}")
    private long expirationMs;

    public String generateToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", user.getRole().name());    // "EMPLOYEE" or "MANAGER"
        claims.put("email", user.getEmail());

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(user.getId().toString())   // sub = userId UUID
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + expirationMs))  // 24h
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();
    }
}
```

**JWT Token Structure (decoded)**:
```json
Header: { "alg": "HS256", "typ": "JWT" }
Payload: {
  "sub": "e1a2b3c4-0001-0001-0001-000000000003",
  "role": "EMPLOYEE",
  "email": "charlie@company.com",
  "iat": 1748000000,
  "exp": 1748086400
}
Signature: HMACSHA256(base64(header) + "." + base64(payload), secret)
```

### Auth Service — Login Flow

```java
@Service
public class AuthService {

    public LoginResponse login(LoginRequest request) {
        // 1. Find user by email
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

        // 2. Check account active
        if (!user.isActive()) throw new BadCredentialsException("Account is inactive");

        // 3. BCrypt match — passwordEncoder.matches() hashes request.getPassword()
        //    and compares to stored hash (never decrypts)
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword()))
            throw new BadCredentialsException("Invalid email or password");

        // 4. Generate JWT
        String token = jwtService.generateToken(user);
        return new LoginResponse(token, user.getId().toString(),
                                 user.getEmail(), user.getRole().name(), user.getFullName());
    }
}
```

### Signup + RabbitMQ Event

```java
public LoginResponse signup(SignupRequest request) {
    // ... validation and user creation ...
    userRepository.save(user);

    // Publish event to RabbitMQ so Employee Service creates the employee profile
    UserRegisteredEvent event = new UserRegisteredEvent(
            user.getId().toString(), user.getEmail(), user.getFullName(),
            user.getRole().name(), request.getDepartment(), request.getManagerId(),
            LocalDate.now(), Year.now().getValue());
    try {
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE,
                                      RabbitMQConfig.USER_REGISTERED_KEY, event);
    } catch (Exception e) {
        log.warn("Could not publish UserRegisteredEvent for {}: {}", user.getEmail(), e.getMessage());
        // Note: user is saved but employee profile may not be created if RabbitMQ is down
    }

    String token = jwtService.generateToken(user);
    return new LoginResponse(token, ...);
}
```

### Data Seeder

```java
@Component
public class DataSeeder implements CommandLineRunner {  // runs on startup

    @Override
    public void run(String... args) {
        if (userRepository.count() == 0) {  // only seed if empty
            String encodedPassword = passwordEncoder.encode("password123");
            createUser("e1a2b3c4-0001-0001-0001-000000000001", "alice@company.com",
                       encodedPassword, User.Role.MANAGER, "Alice Johnson");
            // ... 4 more users ...
        }
    }
}
```

**`CommandLineRunner`** — Spring Boot interface. The `run()` method executes after the application context is fully loaded. Used here to seed initial test data.

### RabbitMQ Config (Auth Service)

```java
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "lms.direct";
    public static final String USER_REGISTERED_QUEUE = "user.registered.queue";
    public static final String USER_REGISTERED_KEY = "user.registered";

    @Bean
    public DirectExchange lmsExchange() {
        return new DirectExchange(EXCHANGE, true, false);
        //                                  ^^^^ durable — survives broker restart
    }

    @Bean
    public Queue userRegisteredQueue() {
        return new Queue(USER_REGISTERED_QUEUE, true);  // true = durable
    }

    @Bean
    public Binding userRegisteredBinding(Queue userRegisteredQueue, DirectExchange lmsExchange) {
        return BindingBuilder.bind(userRegisteredQueue)
                             .to(lmsExchange)
                             .with(USER_REGISTERED_KEY);
    }

    @Bean
    public Jackson2JsonMessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();  // serialize POJOs as JSON
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter());  // use JSON converter
        return template;
    }
}
```

### REST Endpoints

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| `POST` | `/api/auth/login` | None | Returns JWT + user info |
| `POST` | `/api/auth/signup` | None | Creates user, publishes event |
| `GET` | `/api/auth/me` | JWT | Returns current user profile |

### Pre-Seeded Users

| UUID | Email | Role | Password |
|------|-------|------|---------|
| `e1a2b3c4-...01` | alice@company.com | MANAGER | password123 |
| `e1a2b3c4-...02` | bob@company.com | MANAGER | password123 |
| `e1a2b3c4-...03` | charlie@company.com | EMPLOYEE | password123 |
| `e1a2b3c4-...04` | diana@company.com | EMPLOYEE | password123 |
| `e1a2b3c4-...05` | evan@company.com | EMPLOYEE | password123 |

---

### Quick Revision — Auth Service

| Annotation | Effect |
|-----------|--------|
| `@EnableWebSecurity` | Activates Spring Security |
| `@Enumerated(EnumType.STRING)` | Stores enum as string in DB |
| `CommandLineRunner` | Seeds data after context loads |

- **BCryptPasswordEncoder** — one-way hash; `matches()` hashes input and compares
- **`SessionCreationPolicy.STATELESS`** — no sessions; each request is self-contained
- JWT contains: `sub` (userId), `role`, `email`, `iat`, `exp`
- Auth publishes `UserRegisteredEvent` → Employee Service auto-creates employee profile

---

<div style="page-break-before: always;"></div>

## 6. Employee Service

### Key Concepts — Interview Definitions

> **Spring Data JPA** lets you define database operations as **method names on a repository interface** — no SQL needed. Spring parses the method name and generates the query automatically. For example, `findByManagerId(UUID id)` generates `SELECT * FROM employees WHERE manager_id = ?`.

> **`@Bulkhead`** is a **concurrency limiter** — it restricts how many threads can simultaneously execute a method. Named after ship bulkheads that isolate flooding to one compartment. If the limit is exceeded, new calls wait briefly or fail fast, preventing thread exhaustion under high load.

> **`@Retry`** is an **automatic retry mechanism** — when a method throws an exception, Resilience4j re-invokes it up to `max-attempts` times with a `wait-duration` pause between tries, before calling the fallback.

**Key interview points:**
- **UUID is shared between Auth and Employee** — when Auth creates a user, it publishes the same UUID to Employee Service, so both services refer to the same person with the same ID
- **`@RequestHeader("X-User-Role")`** — reads the role injected by the Gateway; no JWT library needed in this service
- **Idempotency check** in `UserRegisteredListener` — `existsById()` before creating employee prevents duplicate records if the message is delivered more than once
- **Self-invocation problem** — `@Retry` must be on a **separate Spring bean** (`EmployeeEventPublisher`), not a private method of the same class; Spring AOP proxies don't intercept `this.method()` calls

---

### Role in Architecture
The Employee Service manages **employee profiles**. It is both a data provider (Feign calls from Leave Service) and an event publisher (RabbitMQ `EmployeeCreatedEvent` that triggers leave balance initialization in Leave Service).

### Key Dependencies (`pom.xml`)

```xml
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
<dependency><groupId>com.h2database</groupId><artifactId>h2</artifactId><scope>runtime</scope></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-amqp</artifactId></dependency>
<dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-netflix-eureka-client</artifactId></dependency>
<!-- Resilience4j for @Bulkhead and @Retry -->
<dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-circuitbreaker-resilience4j</artifactId></dependency>
<dependency><groupId>io.micrometer</groupId><artifactId>micrometer-tracing-bridge-brave</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
```

### Main Class

```java
@SpringBootApplication
@EnableDiscoveryClient
public class EmployeeServiceApplication { ... }
```

### `application.properties`

```properties
server.port=8082
spring.application.name=employee-service

spring.datasource.url=jdbc:h2:mem:employeedb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=

spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop

spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=5672
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}

eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
eureka.instance.prefer-ip-address=true

# Bulkhead — limits concurrent reads to protect threads
resilience4j.bulkhead.instances.employee-read.max-concurrent-calls=20
resilience4j.bulkhead.instances.employee-read.max-wait-duration=500ms

# Retry — 3 attempts for transient RabbitMQ failures
resilience4j.retry.instances.rabbitmq-publish.max-attempts=3
resilience4j.retry.instances.rabbitmq-publish.wait-duration=500ms

management.endpoints.web.exposure.include=health,info,bulkheads
management.health.bulkheads.enabled=true
```

### Employee Entity

```java
@Entity
@Table(name = "employees")
public class Employee {
    @Id
    private UUID id;                    // SAME UUID as Auth user — not auto-generated

    @Column(nullable = false)
    private String fullName;

    @Column(unique = true, nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;                  // EMPLOYEE or MANAGER

    @Column(nullable = false)
    private String department;

    private UUID managerId;             // null for managers; references another Employee.id

    private LocalDate joiningDate;

    private boolean active = true;

    public enum Role { EMPLOYEE, MANAGER }
}
```

### Employee Controller — Role Enforcement via Headers

```java
@RestController
@RequestMapping("/api/employees")
public class EmployeeController {

    @GetMapping
    public ResponseEntity<ApiResponse<Page<EmployeeResponse>>> getAllEmployees(
            @RequestHeader("X-User-Role") String role,    // injected by gateway
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("Access denied"));
        }
        return ResponseEntity.ok(ApiResponse.success("Employees retrieved",
                employeeService.getAllEmployees(page, size)));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<EmployeeResponse>> getMyProfile(
            @RequestHeader("X-User-Id") String userId) {   // no role check — anyone can get own profile
        return ResponseEntity.ok(ApiResponse.success("Profile retrieved",
                employeeService.getMyProfile(userId)));
    }
}
```

**Key Design**: No JWT library is needed in Employee Service. The gateway already validated the token and injected `X-User-Id` and `X-User-Role` headers. Controllers just read them with `@RequestHeader`.

### Employee Service — @Bulkhead Usage

```java
@Service
public class EmployeeService {

    @Bulkhead(name = "employee-read", type = Bulkhead.Type.SEMAPHORE)
    public Page<EmployeeResponse> getAllEmployees(int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("fullName").ascending());
        return employeeRepository.findAll(pageable).map(EmployeeResponse::from);
    }
}
```

**`@Bulkhead(type = Bulkhead.Type.SEMAPHORE)`** — Limits concurrent threads accessing this method. If more than `max-concurrent-calls=20` are active, subsequent calls wait up to `max-wait-duration=500ms`, then get `BulkheadFullException`. This prevents thread exhaustion under high load.

### Employee Event Publisher — @Retry Usage

```java
@Component
public class EmployeeEventPublisher {

    @Retry(name = "rabbitmq-publish", fallbackMethod = "publishFallback")
    public void publishEmployeeCreated(EmployeeCreatedEvent event) {
        rabbitTemplate.convertAndSend(
            RabbitMQConfig.EXCHANGE,
            RabbitMQConfig.EMPLOYEE_CREATED_KEY,
            event);
    }

    private void publishFallback(EmployeeCreatedEvent event, Throwable t) {
        log.error("Failed to publish EmployeeCreatedEvent after retries. employeeId={}, error={}",
                event.getEmployeeId(), t.getMessage());
        // Employee is saved — leave balances must be manually initialized
    }
}
```

**`@Retry`** — Automatically retries on exception. With `max-attempts=3` and `wait-duration=500ms`, it will try 3 times with 500ms pauses. The `fallbackMethod` is called when all retries are exhausted.

### UserRegisteredListener — Consuming Auth Events

```java
@Component
public class UserRegisteredListener {

    @RabbitListener(queues = RabbitMQConfig.USER_REGISTERED_QUEUE)
    public void handleUserRegistered(UserRegisteredEvent event) {
        UUID userId = UUID.fromString(event.getUserId());

        // Idempotency check — don't create duplicate employees
        if (employeeRepository.existsById(userId)) {
            log.warn("Employee already exists for userId={}, skipping", userId);
            return;
        }

        Employee emp = new Employee();
        emp.setId(userId);
        emp.setFullName(event.getFullName());
        emp.setEmail(event.getEmail());
        emp.setRole(Employee.Role.valueOf(event.getRole().toUpperCase()));
        emp.setDepartment(event.getDepartment() != null ? event.getDepartment() : "General");
        emp.setManagerId(event.getManagerId() != null ? UUID.fromString(event.getManagerId()) : null);
        emp.setJoiningDate(event.getJoiningDate() != null ? event.getJoiningDate() : LocalDate.now());
        emp.setActive(true);
        employeeRepository.save(emp);

        // Re-publish EmployeeCreatedEvent to initialize leave balances in Leave Service
        EmployeeCreatedEvent createdEvent = new EmployeeCreatedEvent(
                emp.getId().toString(), emp.getEmail(), emp.getFullName(),
                emp.getJoiningDate(), Year.now().getValue());
        eventPublisher.publishEmployeeCreated(createdEvent);
    }
}
```

### Employee Repository

```java
public interface EmployeeRepository extends JpaRepository<Employee, UUID> {
    Optional<Employee> findByEmail(String email);
    List<Employee> findByManagerId(UUID managerId);   // get all team members
    Page<Employee> findAll(Pageable pageable);
}
```

**Spring Data JPA derived queries** — method name is parsed to generate JPQL. `findByManagerId` → `SELECT e FROM Employee e WHERE e.managerId = ?1`.

### REST Endpoints

| Method | Path | Role | Description |
|--------|------|------|-------------|
| `GET` | `/api/employees` | MANAGER | All employees (paginated) |
| `GET` | `/api/employees/me` | ANY | Own profile |
| `GET` | `/api/employees/{id}` | EMPLOYEE(own) / MANAGER | By ID |
| `GET` | `/api/employees/team/{managerId}` | MANAGER | Team members |
| `POST` | `/api/employees` | MANAGER | Create + publish event |
| `PUT` | `/api/employees/{id}` | MANAGER | Update |

---

### Quick Revision — Employee Service

| Annotation | Effect |
|-----------|--------|
| `@Bulkhead(type = SEMAPHORE)` | Limits concurrent access to a method |
| `@Retry(name=..., fallbackMethod=...)` | Auto-retry with fallback |
| `@RabbitListener(queues=...)` | Listens to a RabbitMQ queue |
| `@RequestHeader("X-User-Role")` | Reads gateway-injected header |

- UUID is **shared** between Auth and Employee services — same ID for a user in both
- Employee event published on both `DataSeeder` and `POST /api/employees`
- `@Retry` wraps `rabbitTemplate.convertAndSend(...)` to handle transient broker failures

---

<div style="page-break-before: always;"></div>

## 7. Leave Service — Most Complex

### Key Concepts — Interview Definitions

> **OpenFeign** is a **declarative HTTP client**. You define an interface with Spring MVC annotations, and Spring generates the actual HTTP implementation at runtime. It integrates with Eureka (service discovery) and Resilience4j (circuit breaker) automatically. The result: calling another microservice looks like calling a regular Java method.

> **`@Transactional`** ensures that all database operations within a method succeed together or all fail together (**atomicity**). In `applyLeave()`, both saving the `LeaveApplication` and updating `LeaveBalance.pendingDays` are inside one transaction — if the balance update fails, the application save is also rolled back.

> **Optimistic Locking (`@Version`)** is a concurrency strategy where JPA adds a `WHERE version = <current>` clause to every UPDATE. If two threads read the same `LeaveBalance` row and both try to update it, the second one gets an `OptimisticLockException` — preventing the "double-spend" problem where two concurrent leave applications both see enough balance and both succeed.

**Key interview points:**
- **`@EnableFeignClients`** must be on the main class — without it, `@FeignClient` interfaces are never proxied and remain plain interfaces
- **`spring.cloud.openfeign.circuitbreaker.enabled=true`** — required to wire Feign calls through Resilience4j Circuit Breaker
- **`@CircuitBreaker`** wraps the entire `approveLeave()` method — if Employee Service is down, the fallback is called immediately without waiting
- **`ignore-exceptions`** — business exceptions like `SecurityException` (wrong manager) are not infrastructure failures; they must not trip the circuit breaker
- **`@PrePersist`** — JPA lifecycle hook; `appliedAt = LocalDateTime.now()` is set automatically before every INSERT, without needing to set it in code
- **Overlap query logic** — `A overlaps B` when `A.start <= B.end AND A.end >= B.start` (classic interval overlap condition)
- **Leave balance state machine:** Apply → `pendingDays += N` | Approve → `usedDays += N, pendingDays -= N` | Reject/Cancel → `pendingDays -= N`

---

### Role in Architecture
The most feature-rich service. It:
- Initializes leave balances when an employee is created (via RabbitMQ)
- Applies 5 business validation rules before accepting a leave request
- Calls Employee Service synchronously (Feign) to verify manager-employee relationships
- Uses Circuit Breaker to handle Employee Service unavailability gracefully
- Publishes notifications asynchronously after every state change

### Key Dependencies (`pom.xml`)

```xml
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
<dependency><groupId>com.h2database</groupId><artifactId>h2</artifactId><scope>runtime</scope></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-amqp</artifactId></dependency>
<!-- OpenFeign for sync calls to Employee Service -->
<dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-openfeign</artifactId></dependency>
<!-- Resilience4j for circuit breaker, bulkhead -->
<dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-circuitbreaker-resilience4j</artifactId></dependency>
<dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-netflix-eureka-client</artifactId></dependency>
<dependency><groupId>io.micrometer</groupId><artifactId>micrometer-tracing-bridge-brave</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
```

### Main Class

```java
@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients       // activates Feign client scanning
public class LeaveServiceApplication { ... }
```

> **`@EnableFeignClients`** — Required to activate Feign proxy generation. Without this, `@FeignClient` interfaces are just regular interfaces with no implementation.

### `application.properties`

```properties
server.port=8083
spring.application.name=leave-service

spring.datasource.url=jdbc:h2:mem:leavedb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop

spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=5672
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}
spring.rabbitmq.listener.simple.retry.enabled=true
spring.rabbitmq.listener.simple.retry.max-attempts=3

eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/

# Enable circuit breaker for Feign clients
spring.cloud.openfeign.circuitbreaker.enabled=true

# Circuit breaker configuration for Employee Service calls
resilience4j.circuitbreaker.instances.employee-service.sliding-window-size=5
resilience4j.circuitbreaker.instances.employee-service.failure-rate-threshold=50
resilience4j.circuitbreaker.instances.employee-service.wait-duration-in-open-state=10s
resilience4j.circuitbreaker.instances.employee-service.permitted-number-of-calls-in-half-open-state=3
resilience4j.circuitbreaker.instances.employee-service.ignore-exceptions=\
    java.lang.SecurityException,\
    jakarta.persistence.EntityNotFoundException,\
    java.lang.IllegalStateException,\
    java.lang.IllegalArgumentException

resilience4j.timelimiter.instances.employee-service.timeout-duration=3s

# Bulkhead for concurrent read limiting
resilience4j.bulkhead.instances.leave-read.max-concurrent-calls=20
resilience4j.bulkhead.instances.leave-read.max-wait-duration=500ms

management.endpoints.web.exposure.include=health,info,circuitbreakers,bulkheads
management.health.circuitbreakers.enabled=true
management.health.bulkheads.enabled=true
```

### Leave Entity — Enums and JPA

```java
// LeaveType.java
public enum LeaveType { CASUAL, SICK, PRIVILEGE }

// LeaveStatus.java
public enum LeaveStatus { PENDING, APPROVED, REJECTED, CANCELLED }

@Entity
@Table(name = "leave_applications")
public class LeaveApplication {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)   // auto UUID generation
    private UUID id;

    @Column(nullable = false)
    private UUID employeeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LeaveType leaveType;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    private int numberOfDays;       // weekdays only
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LeaveStatus status = LeaveStatus.PENDING;

    private UUID managerId;
    private String managerComment;
    private LocalDateTime appliedAt;
    private LocalDateTime actionTakenAt;

    @PrePersist
    protected void onCreate() {
        appliedAt = LocalDateTime.now();    // automatically set on insert
    }
}
```

### Leave Balance — Optimistic Locking

```java
@Entity
@Table(name = "leave_balances",
       uniqueConstraints = {
           @UniqueConstraint(columnNames = {"employee_id", "leave_type", "leave_year"})
       })
public class LeaveBalance {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "leave_type")
    private LeaveType leaveType;

    @Column(name = "leave_year")
    private int year;       // named "leave_year" — "year" conflicts with SQL reserved words in H2

    private int totalDays;   // CASUAL=12, SICK=10, PRIVILEGE=15
    private int usedDays = 0;
    private int pendingDays = 0;

    @Version                 // JPA optimistic locking
    private long version;

    // Derived — not stored in DB
    public int getAvailableDays() {
        return totalDays - usedDays - pendingDays;
    }
}
```

**`@Version`** — JPA optimistic locking. On every `save()`, JPA includes `WHERE version = <current>` in the UPDATE statement. If two transactions read the same row and both try to update, the second one fails with `OptimisticLockException`. This prevents the "double-spend" problem where two concurrent leave applications could both pass the balance check.

### OpenFeign Client

```java
@FeignClient(name = "employee-service", fallback = EmployeeClientFallback.class)
public interface EmployeeClient {

    @GetMapping("/api/employees/{id}")
    ApiResponse<EmployeeResponse> getEmployee(
            @PathVariable("id") String id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String userRole);

    @GetMapping("/api/employees/team/{managerId}")
    ApiResponse<List<EmployeeResponse>> getTeamMembers(
            @PathVariable("managerId") String managerId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String userRole);
}
```

**`@FeignClient(name = "employee-service")`** — The `name` must match the `spring.application.name` of the target service. Feign uses Eureka to resolve the actual host. The fallback class handles circuit-breaker open state.

```java
@Component
public class EmployeeClientFallback implements EmployeeClient {

    @Override
    public ApiResponse<EmployeeResponse> getEmployee(String id, String userId, String userRole) {
        log.warn("Employee service circuit breaker triggered for employee id: {}", id);
        return null;    // null signals caller that service is unavailable
    }

    @Override
    public ApiResponse<List<EmployeeResponse>> getTeamMembers(String managerId, String userId, String userRole) {
        log.warn("Employee service circuit breaker triggered for getTeamMembers, managerId: {}", managerId);
        return null;
    }
}
```

### Leave Application Service — Core Business Logic

```java
@Service
public class LeaveApplicationService {

    // Apply for leave
    @Transactional
    public LeaveApplicationResponse applyLeave(String employeeId, LeaveApplicationRequest request) {
        UUID empId = UUID.fromString(employeeId);
        LeaveType leaveType = LeaveType.valueOf(request.getLeaveType().toUpperCase());

        // Get balance + count weekdays
        LeaveBalance balance = leaveBalanceService.getBalance(empId, leaveType);
        int days = validationService.countWeekdays(request.getStartDate(), request.getEndDate());

        // Validate all 5 rules
        validationService.validate(empId, request.getStartDate(), request.getEndDate(), days, balance);

        // Save application
        LeaveApplication application = new LeaveApplication();
        application.setEmployeeId(empId);
        application.setLeaveType(leaveType);
        application.setStartDate(request.getStartDate());
        application.setEndDate(request.getEndDate());
        application.setNumberOfDays(days);
        application.setReason(request.getReason());
        application.setStatus(LeaveStatus.PENDING);
        LeaveApplication saved = leaveApplicationRepository.save(application);

        // Update balance: pendingDays += days
        balance.setPendingDays(balance.getPendingDays() + days);
        leaveBalanceRepository.save(balance);

        // Notify asynchronously
        publishNotification(employeeId, "Leave Application Submitted",
                "Your " + leaveType.name() + " leave from " + request.getStartDate() +
                " to " + request.getEndDate() + " has been submitted.", "LEAVE_APPLIED");

        return LeaveApplicationResponse.from(saved);
    }

    // Approve leave — uses @CircuitBreaker
    @CircuitBreaker(name = "employee-service", fallbackMethod = "approveLeaveServiceUnavailable")
    @Transactional
    public LeaveApplicationResponse approveLeave(String id, ApprovalRequest approval, String managerId) {
        LeaveApplication app = leaveApplicationRepository.findById(UUID.fromString(id))
                .orElseThrow(() -> new EntityNotFoundException("Leave application not found: " + id));

        if (app.getStatus() != LeaveStatus.PENDING) {
            throw new IllegalStateException("Only PENDING applications can be approved");
        }

        // Feign call to verify manager relationship
        ApiResponse<EmployeeResponse> empResponse = employeeClient.getEmployee(
                app.getEmployeeId().toString(), managerId, "MANAGER");

        if (empResponse == null || empResponse.getData() == null) {
            throw new RuntimeException("Employee service unavailable.");
        }

        EmployeeResponse employee = empResponse.getData();
        if (employee.getManagerId() == null ||
            !employee.getManagerId().toString().equals(managerId)) {
            throw new SecurityException("You are not the manager of this employee");
        }

        app.setStatus(LeaveStatus.APPROVED);
        app.setManagerId(UUID.fromString(managerId));
        app.setManagerComment(approval.getComment());
        app.setActionTakenAt(LocalDateTime.now());
        leaveApplicationRepository.save(app);

        // Balance update: usedDays += days, pendingDays -= days
        LeaveBalance balance = leaveBalanceService.getBalance(app.getEmployeeId(), app.getLeaveType());
        balance.setUsedDays(balance.getUsedDays() + app.getNumberOfDays());
        balance.setPendingDays(balance.getPendingDays() - app.getNumberOfDays());
        leaveBalanceRepository.save(balance);

        publishNotification(app.getEmployeeId().toString(), "Leave Approved", "...", "LEAVE_APPROVED");
        return LeaveApplicationResponse.from(app);
    }

    // Circuit breaker fallback — re-throws business exceptions, swallows infrastructure ones
    private LeaveApplicationResponse approveLeaveServiceUnavailable(
            String id, ApprovalRequest approval, String managerId, Throwable t) {
        if (t instanceof SecurityException se) throw se;
        if (t instanceof EntityNotFoundException nfe) throw nfe;
        if (t instanceof IllegalStateException ise) throw ise;
        throw new RuntimeException("Employee Service is currently unavailable. Try again later.");
    }
}
```

### Leave Validation Service

```java
@Service
public class LeaveValidationService {

    public void validate(UUID empId, LocalDate startDate, LocalDate endDate,
                         int days, LeaveBalance balance) {
        // Rule 1: Cannot apply for past dates
        if (startDate.isBefore(LocalDate.now()))
            throw new IllegalArgumentException("Start date cannot be in the past");

        // Rule 2: End must be after start
        if (endDate.isBefore(startDate))
            throw new IllegalArgumentException("End date must be on or after start date");

        // Rule 3: At least one working day
        if (days < 1)
            throw new IllegalArgumentException("Leave must include at least one working day");

        // Rule 4: Sufficient balance
        if (balance.getAvailableDays() < days)
            throw new InsufficientLeaveBalanceException(
                "Insufficient leave balance. Available: " + balance.getAvailableDays() +
                ", Requested: " + days);

        // Rule 5: No overlapping leaves
        List<LeaveApplication> overlapping = leaveApplicationRepository
                .findOverlapping(empId, startDate, endDate);
        if (!overlapping.isEmpty())
            throw new LeaveOverlapException("Leave overlaps with an existing application");
    }

    public int countWeekdays(LocalDate start, LocalDate end) {
        int count = 0;
        LocalDate date = start;
        while (!date.isAfter(end)) {
            DayOfWeek day = date.getDayOfWeek();
            if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) count++;
            date = date.plusDays(1);
        }
        return count;
    }
}
```

### Leave Balance Service

```java
@Service
public class LeaveBalanceService {

    public void initializeBalances(UUID employeeId, int year) {
        int[] totals = {12, 10, 15};   // CASUAL=12, SICK=10, PRIVILEGE=15
        LeaveType[] types = {LeaveType.CASUAL, LeaveType.SICK, LeaveType.PRIVILEGE};
        for (int i = 0; i < types.length; i++) {
            boolean exists = leaveBalanceRepository
                    .findByEmployeeIdAndLeaveTypeAndYear(employeeId, types[i], year).isPresent();
            if (!exists) {             // idempotent — won't duplicate balances
                LeaveBalance balance = new LeaveBalance();
                balance.setEmployeeId(employeeId);
                balance.setLeaveType(types[i]);
                balance.setYear(year);
                balance.setTotalDays(totals[i]);
                leaveBalanceRepository.save(balance);
            }
        }
    }
}
```

### Overlap Detection Query

```java
public interface LeaveApplicationRepository extends JpaRepository<LeaveApplication, UUID>,
        JpaSpecificationExecutor<LeaveApplication> {

    @Query("SELECT l FROM LeaveApplication l WHERE l.employeeId = :empId " +
           "AND l.status IN ('PENDING', 'APPROVED') " +
           "AND l.startDate <= :endDate AND l.endDate >= :startDate")
    List<LeaveApplication> findOverlapping(@Param("empId") UUID empId,
                                           @Param("startDate") LocalDate startDate,
                                           @Param("endDate") LocalDate endDate);
}
```

**JPQL Overlap Logic**: `A overlaps B` when `A.start <= B.end AND A.end >= B.start`. This is a classic interval overlap condition.

### Employee Event Listener (Leave Service)

```java
@Component
public class EmployeeEventListener {

    @Autowired
    private LeaveBalanceService leaveBalanceService;

    @RabbitListener(queues = RabbitMQConfig.EMPLOYEE_CREATED_QUEUE)
    public void onEmployeeCreated(EmployeeCreatedEvent event) {
        log.info("Received EmployeeCreatedEvent for employee: {}", event.getEmployeeId());
        try {
            leaveBalanceService.initializeBalances(
                    UUID.fromString(event.getEmployeeId()), event.getYear());
        } catch (Exception e) {
            log.error("Failed to initialize leave balances: {}", e.getMessage());
            throw e;   // re-throwing causes RabbitMQ retry
        }
    }
}
```

### REST Endpoints

| Method | Path | Role | Description |
|--------|------|------|-------------|
| `POST` | `/api/leaves` | EMPLOYEE | Apply for leave |
| `GET` | `/api/leaves` | ANY | Own leave history |
| `GET` | `/api/leaves/{id}` | EMPLOYEE(own)/MANAGER | Specific application |
| `PUT` | `/api/leaves/{id}/cancel` | EMPLOYEE | Cancel PENDING leave |
| `PUT` | `/api/leaves/{id}/approve` | MANAGER | Approve + comment |
| `PUT` | `/api/leaves/{id}/reject` | MANAGER | Reject + comment |
| `GET` | `/api/leaves/team` | MANAGER | Team's pending leaves |
| `GET` | `/api/leaves/balances` | EMPLOYEE | Own balances (current year) |
| `GET` | `/api/leaves/balances/{id}` | MANAGER | Employee's balances |

---

### Quick Revision — Leave Service

| Annotation | Effect |
|-----------|--------|
| `@EnableFeignClients` | Scans and activates Feign proxies |
| `@FeignClient(name=..., fallback=...)` | Declares sync inter-service HTTP client |
| `@CircuitBreaker(name=..., fallbackMethod=...)` | Wraps method with circuit breaker |
| `@Bulkhead(name=..., type=SEMAPHORE)` | Limits concurrent access |
| `@Version` | JPA optimistic locking |
| `@PrePersist` | Hook: sets `appliedAt` automatically on insert |
| `@Transactional` | Ensures balance update + application save are atomic |
| `@Query` | Custom JPQL for overlap detection |

**Balance state machine**:
- Apply → `pendingDays += days`
- Approve → `usedDays += days`, `pendingDays -= days`
- Reject / Cancel → `pendingDays -= days`
- `availableDays = totalDays - usedDays - pendingDays` (computed, not stored)

**5 Validation Rules**: past date | end before start | zero weekdays | insufficient balance | overlap

---

<div style="page-break-before: always;"></div>

## 8. Notification Service

### Key Concepts — Interview Definitions

> **Asynchronous messaging** means the sender (producer) publishes a message to a broker and **does not wait** for the receiver to process it. The producer continues executing immediately. This **decouples** services — Leave Service doesn't care when or if Notification Service processes the notification; it just drops the event in the queue and moves on.

> **Why re-throw in a `@RabbitListener`?** When a listener method throws an exception, Spring AMQP can **retry** the message delivery. With `spring.rabbitmq.listener.simple.retry.enabled=true` and `max-attempts=3`, the message is re-delivered up to 3 times before being discarded (or sent to a Dead Letter Queue). Swallowing the exception would silently lose the message.

**Key interview points:**
- **Simplest service** — it only receives events and persists them; no Feign calls, no JWT library, no outbound messaging
- **`@PrePersist`** sets `receivedAt` automatically on every `NotificationLog` insert
- **Role checks via headers** — reads `X-User-Role` from the gateway-injected header; no Spring Security config needed
- **In production:** Replace `log.info()` in `processNotification()` with actual email/SMS sending (e.g., AWS SES, Twilio)
- **`spring-rabbit-test`** — test dependency for in-memory RabbitMQ in unit/integration tests

---

### Role in Architecture
A **pure consumer** service. It listens to the `notification.queue` and logs every notification event to the database. No JWT library, no Feign calls — simplest service in the system.

### Key Dependencies (`pom.xml`)

```xml
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-web</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-data-jpa</artifactId></dependency>
<dependency><groupId>com.h2database</groupId><artifactId>h2</artifactId><scope>runtime</scope></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-amqp</artifactId></dependency>
<dependency><groupId>org.springframework.cloud</groupId><artifactId>spring-cloud-starter-netflix-eureka-client</artifactId></dependency>
<dependency><groupId>io.micrometer</groupId><artifactId>micrometer-tracing-bridge-brave</artifactId></dependency>
<dependency><groupId>org.springframework.boot</groupId><artifactId>spring-boot-starter-actuator</artifactId></dependency>
<dependency><groupId>org.springframework.amqp</groupId><artifactId>spring-rabbit-test</artifactId><scope>test</scope></dependency>
```

### `application.properties`

```properties
server.port=8084
spring.application.name=notification-service

spring.datasource.url=jdbc:h2:mem:notificationdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.jpa.database-platform=org.hibernate.dialect.H2Dialect
spring.jpa.hibernate.ddl-auto=create-drop

spring.rabbitmq.host=${RABBITMQ_HOST:localhost}
spring.rabbitmq.port=5672
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}
spring.rabbitmq.listener.simple.retry.enabled=true
spring.rabbitmq.listener.simple.retry.max-attempts=3   # retry failed listeners 3x

eureka.client.service-url.defaultZone=http://eureka-server:8761/eureka/
```

### Notification Listener

```java
@Component
public class NotificationListener {

    @RabbitListener(queues = RabbitMQConfig.NOTIFICATION_QUEUE)
    public void onNotificationEvent(NotificationEvent event) {
        log.info("Received NotificationEvent: type={}, recipient={}",
                 event.getType(), event.getRecipientId());
        try {
            notificationService.processNotification(event);
        } catch (Exception e) {
            log.error("Failed to process notification: {}", e.getMessage());
            throw e;    // re-throw forces RabbitMQ to retry (up to max-attempts=3)
        }
    }
}
```

**Why re-throw?** If the listener throws an exception, Spring AMQP can retry the message. With `spring.rabbitmq.listener.simple.retry.enabled=true` and `max-attempts=3`, it will retry 3 times before sending to dead-letter queue (or discarding).

### Notification Log Entity

```java
@Entity
@Table(name = "notification_logs")
public class NotificationLog {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String recipientId;           // Employee UUID

    private String recipientEmail;

    @Column(nullable = false)
    private String subject;

    @Column(length = 2000)
    private String message;

    @Column(nullable = false)
    private String type;                  // LEAVE_APPLIED, LEAVE_APPROVED, etc.

    private LocalDateTime receivedAt;
    private boolean processed = true;

    @PrePersist
    protected void onCreate() {
        receivedAt = LocalDateTime.now();
    }
}
```

### Notification Service — Processing

```java
@Service
public class NotificationService {

    public void processNotification(NotificationEvent event) {
        // In a real system: send email/SMS here
        // In this system: just log + persist
        log.info("[NOTIFICATION] Type={} | Recipient={} | Subject={} | Message={}",
                event.getType(), event.getRecipientId(),
                event.getSubject(), event.getMessage());

        NotificationLog log = new NotificationLog();
        log.setRecipientId(event.getRecipientId());
        log.setRecipientEmail(event.getRecipientEmail());
        log.setSubject(event.getSubject());
        log.setMessage(event.getMessage());
        log.setType(event.getType());
        log.setProcessed(true);
        notificationLogRepository.save(log);
    }
}
```

### Notification Controller — Role Checks via Headers

```java
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<List<NotificationLog>>> getMyNotifications(
            @RequestHeader("X-User-Id") String userId) {
        return ResponseEntity.ok(ApiResponse.success("Notifications retrieved",
                notificationService.getMyNotifications(userId)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<Page<NotificationLog>>> getAllNotifications(
            @RequestHeader("X-User-Role") String role,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (!"MANAGER".equals(role)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error("Access denied"));
        }
        return ResponseEntity.ok(ApiResponse.success("All notifications retrieved",
                notificationService.getAllNotifications(page, size)));
    }
}
```

### REST Endpoints

| Method | Path | Role | Description |
|--------|------|------|-------------|
| `GET` | `/api/notifications/me` | ANY | Own notification logs |
| `GET` | `/api/notifications` | MANAGER | All logs (paginated) |
| `GET` | `/api/notifications/employee/{id}` | MANAGER | Logs for specific employee |

---

### Quick Revision — Notification Service

| Concept | Detail |
|---------|--------|
| `@RabbitListener(queues=...)` | Subscribes to a RabbitMQ queue |
| `@PrePersist` | Auto-sets `receivedAt` on insert |
| Re-throw in listener | Triggers RabbitMQ retry mechanism |
| `spring.rabbitmq.listener.simple.retry.max-attempts=3` | Max retry count per message |

- Simplest service: receive → log → persist
- No JWT library needed — reads `X-User-Id` / `X-User-Role` headers
- In production: replace `log.info()` with actual email/SMS sending

---

<div style="page-break-before: always;"></div>

## 9. RabbitMQ with Spring Boot — Deep Dive

### What is a Message Broker? — Interview Definition

> **A Message Broker** is middleware that **receives messages from producers, stores them, and delivers them to consumers**. It decouples services so they don't need to know about each other directly. Producers publish to the broker; consumers subscribe. If the consumer is down, the broker holds the message until it recovers.

> **RabbitMQ** is an open-source message broker that implements the **AMQP (Advanced Message Queuing Protocol)** standard. It uses an **Exchange → Binding → Queue** model to route messages.

**Synchronous vs Asynchronous Communication — Interview Table:**

| | Synchronous (REST/Feign) | Asynchronous (RabbitMQ) |
|-|--------------------------|-------------------------|
| **How** | Caller waits for response | Caller sends and continues |
| **Coupling** | Caller needs target to be UP | Caller doesn't care if target is down |
| **Use case** | Need data back immediately (approval check) | Fire-and-forget (notifications, events) |
| **Failure handling** | Circuit breaker on the caller side | Broker holds message; consumer retries |
| **Example in project** | Leave → Employee (Feign) | Leave → Notification (RabbitMQ) |

**Key interview points:**
- **Exchange types:** `Direct` (exact key match), `Topic` (wildcard patterns), `Fanout` (broadcast to all queues) — this project uses `DirectExchange`
- **`durable=true`** on Exchange and Queue — they survive a RabbitMQ broker restart; messages are not lost
- **`Jackson2JsonMessageConverter`** must be set on both the `@Bean` config AND on `RabbitTemplate` — without setting it on the template, messages are sent as bytes, not JSON
- **Idempotency** — consumers check for existing records before processing (e.g., `existsById()` in `UserRegisteredListener`) because messages can be re-delivered
- **Why declare the same Exchange/Queue in multiple services?** RabbitMQ creates them if they don't exist — it's idempotent. Each service declares what it needs so it works regardless of startup order

---

### Core Concepts

| Concept | Description |
|---------|-------------|
| **Producer** | Sends messages to an Exchange |
| **Exchange** | Routes messages to Queues based on routing keys |
| **Binding** | Rule connecting an Exchange to a Queue with a routing key |
| **Queue** | Buffer that holds messages until consumed |
| **Consumer** | Service that reads messages from a Queue |

### Exchange Types

| Type | Routing Logic |
|------|--------------|
| **Direct** | Message goes to queue whose binding key exactly matches routing key |
| **Topic** | Pattern matching on routing key (`*` = one word, `#` = many words) |
| **Fanout** | Broadcasts to ALL bound queues, ignores routing key |
| **Headers** | Routes based on message headers |

**This system uses `DirectExchange`** — exact routing key match.

### RabbitMQ Message Flow

![alt text](image.png)

### Our Exchange Design

```
Exchange: lms.direct (DirectExchange, durable=true, autoDelete=false)
│
├── Routing Key: "employee.created"
│       └── Queue: "employee.created.queue" (durable=true)
│               └── Consumer: Leave Service (EmployeeEventListener)
│                   → Action: initializeBalances()
│
├── Routing Key: "notification.send"
│       └── Queue: "notification.queue" (durable=true)
│               └── Consumer: Notification Service (NotificationListener)
│                   → Action: log + persist NotificationLog
│
└── Routing Key: "user.registered"
        └── Queue: "user.registered.queue" (durable=true)
                └── Consumer: Employee Service (UserRegisteredListener)
                    → Action: create Employee profile
```

### RabbitMQ Configuration (common pattern across services)

```java
@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "lms.direct";
    public static final String EMPLOYEE_CREATED_QUEUE = "employee.created.queue";
    public static final String EMPLOYEE_CREATED_KEY = "employee.created";
    public static final String NOTIFICATION_QUEUE = "notification.queue";
    public static final String NOTIFICATION_KEY = "notification.send";

    @Bean
    public DirectExchange lmsExchange() {
        return new DirectExchange(EXCHANGE, true, false);
        //                        name    durable  autoDelete
        // durable=true → exchange survives RabbitMQ restart
        // autoDelete=false → won't delete when last binding is removed
    }

    @Bean
    public Queue employeeCreatedQueue() {
        return new Queue(EMPLOYEE_CREATED_QUEUE, true);  // durable=true
    }

    @Bean
    public Queue notificationQueue() {
        return new Queue(NOTIFICATION_QUEUE, true);
    }

    @Bean
    public Binding employeeCreatedBinding(Queue employeeCreatedQueue, DirectExchange lmsExchange) {
        return BindingBuilder
                .bind(employeeCreatedQueue)     // bind this queue
                .to(lmsExchange)                // to this exchange
                .with(EMPLOYEE_CREATED_KEY);    // with this routing key
    }

    @Bean
    public Binding notificationBinding(Queue notificationQueue, DirectExchange lmsExchange) {
        return BindingBuilder.bind(notificationQueue).to(lmsExchange).with(NOTIFICATION_KEY);
    }

    @Bean
    public Jackson2JsonMessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();  // POJO ↔ JSON serialization
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(messageConverter());  // must set converter on template too!
        return template;
    }
}
```

**Why define the same Exchange/Queue/Binding in multiple services?**
RabbitMQ creates them if they don't exist yet. Declaring them is idempotent — if they already exist with the same configuration, it's a no-op. Each service declares what it needs so it can function independently regardless of startup order.

### Publishing Messages

```java
// In AuthService.signup():
rabbitTemplate.convertAndSend(
    RabbitMQConfig.EXCHANGE,         // exchange name
    RabbitMQConfig.USER_REGISTERED_KEY,  // routing key
    event                            // POJO → serialized to JSON by Jackson2JsonMessageConverter
);

// In LeaveApplicationService.publishNotification():
private void publishNotification(String recipientId, String subject, String message, String type) {
    try {
        NotificationEvent event = new NotificationEvent(recipientId, "", subject, message, type);
        rabbitTemplate.convertAndSend(
            RabbitMQConfig.EXCHANGE,
            RabbitMQConfig.NOTIFICATION_KEY,
            event);
    } catch (Exception e) {
        // Don't fail the main operation if notification fails
    }
}
```

### Consuming Messages

```java
@Component
public class NotificationListener {

    @RabbitListener(queues = RabbitMQConfig.NOTIFICATION_QUEUE)
    public void onNotificationEvent(NotificationEvent event) {
        // event is automatically deserialized from JSON by Jackson2JsonMessageConverter
        notificationService.processNotification(event);
    }
}
```

**`@RabbitListener`** — Spring AMQP creates a thread pool listener container. Each message is deserialized using `Jackson2JsonMessageConverter` and passed to the method. The method parameter type must match the JSON structure.

### Connection Configuration

```properties
# application.properties — connection to RabbitMQ broker
spring.rabbitmq.host=${RABBITMQ_HOST:localhost}    # host (env var override for Docker)
spring.rabbitmq.port=5672                           # AMQP port (default)
spring.rabbitmq.username=${RABBITMQ_USER:guest}
spring.rabbitmq.password=${RABBITMQ_PASS:guest}

# Retry on listener failure
spring.rabbitmq.listener.simple.retry.enabled=true
spring.rabbitmq.listener.simple.retry.max-attempts=3
```

### Message Flow — Full Example

**Scenario**: Employee Charlie applies for CASUAL leave

```
1. POST /api/leaves  (Charlie's token)
   → Gateway validates JWT, injects X-User-Id=charlie-uuid, X-User-Role=EMPLOYEE
   → Routes to Leave Service

2. LeaveApplicationService.applyLeave()
   → Validates 5 rules
   → Saves LeaveApplication (status=PENDING)
   → balance.pendingDays += 5
   → rabbitTemplate.convertAndSend("lms.direct", "notification.send", NotificationEvent)
         {type: "LEAVE_APPLIED", recipientId: "charlie-uuid", subject: "Leave Submitted", ...}

3. RabbitMQ routes message:
   lms.direct + "notification.send" → notification.queue

4. Notification Service (NotificationListener.onNotificationEvent)
   → Receives NotificationEvent
   → Logs: [NOTIFICATION] Type=LEAVE_APPLIED | Recipient=charlie-uuid | ...
   → Saves NotificationLog to H2

5. Charlie GETs /api/notifications/me
   → Sees the notification log
```

### RabbitMQ Management UI
Access at `http://localhost:15672` (guest/guest) to:
- View queues, message counts, throughput
- Manually publish test messages
- Monitor consumer connections

---

### Quick Revision — RabbitMQ

| Concept | Key Detail |
|---------|-----------|
| `DirectExchange` | Routes on exact routing key match |
| `durable=true` | Survives broker restart |
| `Jackson2JsonMessageConverter` | POJO ↔ JSON; set on both `@Bean Queue` config AND `RabbitTemplate` |
| `@RabbitListener(queues=...)` | Creates listener container; auto-deserializes message |
| Re-throw in listener | Triggers retry (`max-attempts=3`) |
| `rabbitTemplate.convertAndSend(exchange, routingKey, object)` | Publishes a message |

**Event flow summary**:
- Auth signup → `user.registered` → Employee Service creates profile
- Employee created → `employee.created` → Leave Service initializes balances
- Leave apply/approve/reject/cancel → `notification.send` → Notification Service logs it

---

<div style="page-break-before: always;"></div>

## 10. Circuit Breaker & Fault Tolerance (Resilience4j)

### What is a Circuit Breaker? — Interview Definition

> **A Circuit Breaker** is a design pattern that **prevents a failing service from being repeatedly called** when it is clearly unavailable. Inspired by electrical circuit breakers — when a fault occurs, the circuit "opens" to stop the flow, protecting the rest of the system.
>
> Without a circuit breaker: if Employee Service is down, every call from Leave Service waits 3 seconds to time out. Under load, 100 concurrent requests × 3s = all threads blocked. The Leave Service itself becomes unresponsive — a **cascade failure**.
>
> With a circuit breaker: after a few failures, the circuit **opens** and subsequent calls **fail immediately** (in microseconds) without even trying Employee Service. This is called **"failing fast"**.

**Resilience4j** is a lightweight fault tolerance library for Java. It provides `@CircuitBreaker`, `@Retry`, `@Bulkhead`, and `@TimeLimiter` annotations.

**Three Circuit Breaker States — the most important interview concept:**

| State | What happens | Transition |
|-------|-------------|------------|
| **CLOSED** | Normal — all calls go through | → OPEN when failure rate ≥ threshold |
| **OPEN** | Failing fast — fallback called immediately, no real calls | → HALF_OPEN after `wait-duration` (10s) |
| **HALF_OPEN** | Probing — lets N test calls through to check recovery | → CLOSED if tests pass; OPEN if any test fails |

**Why HALF_OPEN?** Prevents "thundering herd" — instead of letting all queued requests through the moment the service recovers, only a controlled trickle (`permitted-number-of-calls-in-half-open-state=3`) tests first.

**Key interview points:**
- **`@CircuitBreaker` is a Spring AOP proxy** — the bean is wrapped in a proxy; calls are intercepted and routed through the CB state machine
- **Self-invocation problem** — `this.method()` bypasses the AOP proxy; `@CircuitBreaker` only works when called through another Spring bean
- **`ignore-exceptions`** — business exceptions (`SecurityException`, `EntityNotFoundException`) are **not infrastructure failures** and must not count toward the failure threshold
- **`@Retry` vs `@CircuitBreaker`:** Use `@Retry` for transient failures (broker hiccups), `@CircuitBreaker` for failing dependencies (service down)
- **`@Bulkhead`** limits **concurrent threads** — prevents one slow endpoint from consuming all available threads and starving others

---

### Why Circuit Breakers?
In a microservices system, services depend on each other. If Employee Service is down, every Feign call from Leave Service would hang for 3 seconds (timeout), then fail. Under load, this exhausts threads and cascades into full system failure. A circuit breaker **short-circuits** these calls after too many failures, returning errors immediately.

### Circuit Breaker States

A circuit breaker has **three states**. Understanding each state is key to understanding why it exists.

```
         failures ≥ threshold                   wait-duration expires
CLOSED ─────────────────────────► OPEN ─────────────────────────► HALF_OPEN
  ▲                                                                     │
  │   all permitted calls succeed                  any call fails       │
  └─────────────────────────────────────────────────────────────────────┘
                                                         │
                                                         ▼
                                                       OPEN (again)
```

#### CLOSED — Normal Operation

This is the default state. Every call goes through normally to the downstream service (e.g., Employee Service). Resilience4j keeps a **sliding window** of the last N calls and tracks how many failed.

- In this project: sliding window = **5 calls**, failure rate threshold = **50%**
- As long as fewer than 3 out of the last 5 calls fail, the circuit stays CLOSED
- Business exceptions (`SecurityException`, `EntityNotFoundException`, etc.) are in `ignore-exceptions` — they are **not counted** as failures because they're valid responses, not infrastructure failures

#### OPEN — Failing Fast

Once the failure rate crosses the threshold (≥50% of last 5 calls failed), the circuit **opens**. In OPEN state:

- **No calls go through** — the circuit breaker immediately calls the fallback method without even attempting the real call
- This is called "failing fast" — instead of waiting 3 seconds for a timeout, the caller gets an error in microseconds
- The circuit stays OPEN for `wait-duration-in-open-state` = **10 seconds**
- This gives the downstream service time to recover without being bombarded by requests

> **Why fail fast?** If Employee Service is down, every pending Feign call blocks a thread for 3s. Under load, 100 concurrent requests × 3s = 300 thread-seconds wasted. With an open circuit, those 100 requests fail instantly and free their threads.

#### HALF-OPEN — Probing Recovery

After the 10-second wait, the circuit moves to HALF-OPEN. This is the "testing the waters" state:

- Allows exactly **3 test calls** through (`permitted-number-of-calls-in-half-open-state=3`)
- If those 3 calls succeed → circuit transitions back to **CLOSED** (service has recovered)
- If any of those 3 calls fail → circuit goes back to **OPEN** for another 10 seconds

This prevents a thundering herd: instead of letting all queued requests through at once the moment the service recovers, HALF-OPEN lets only a controlled trickle probe the service first.

---

### How `@CircuitBreaker` Works — Under the Hood

`@CircuitBreaker` is a **Spring AOP annotation**. When Spring sees this annotation on a method, it wraps the bean in a proxy. Here is exactly what happens when a caller invokes an annotated method:

```
Caller → [CB Proxy] → checks state
                         │
              ┌──────────┴──────────┐
           CLOSED                 OPEN
              │                     │
         Real method           Fallback called
         executes               immediately
              │                     │
         Success? → record      Returns fallback value
         Failure? → record         (or throws fallback exception)
              │
         Threshold breached?
              │
           OPEN circuit
```

**Step-by-step flow for `approveLeave()`**:

1. Manager calls `POST /leaves/{id}/approve`
2. Leave Service's `@CircuitBreaker` proxy intercepts the call
3. Proxy checks: is the `employee-service` circuit CLOSED?
   - **Yes** → calls the real `approveLeave()` method, which calls `employeeClient.getEmployee()` via Feign
   - **No (OPEN)** → immediately calls `approveLeaveServiceUnavailable(..., t)` without attempting the Feign call
4. If the real method throws an exception:
   - Is it in `ignore-exceptions`? → **not counted**, exception propagates normally (no fallback)
   - Is it a real failure (Feign error, timeout)? → **counted**, fallback called, failure recorded in sliding window

**Fallback method rules**:
- Must be in the **same class** as the annotated method
- Must have the **exact same parameters** plus a `Throwable` as the last parameter
- Must have the **same return type**
- Can be `private` — Spring AOP can still call it

```java
// Original method signature:
public LeaveApplicationResponse approveLeave(String id, ApprovalRequest approval, String managerId)

// Fallback must match + add Throwable:
private LeaveApplicationResponse approveLeaveServiceUnavailable(
        String id, ApprovalRequest approval, String managerId, Throwable t)
```

**The `ignore-exceptions` pattern explained**:

Without `ignore-exceptions`, a `SecurityException` ("you are not the manager") would be counted as a circuit breaker failure. After 3 such exceptions out of 5 calls, the circuit would open — even though Employee Service is perfectly healthy. `ignore-exceptions` tells Resilience4j: "these exceptions mean the service responded correctly; do not count them."

The fallback also re-throws business exceptions manually as a second safety net:
```java
private LeaveApplicationResponse approveLeaveServiceUnavailable(..., Throwable t) {
    if (t instanceof SecurityException se) throw se;      // not infra — re-throw
    if (t instanceof EntityNotFoundException nfe) throw nfe;
    if (t instanceof IllegalStateException ise) throw ise;
    throw new RuntimeException("Employee Service unavailable. Try again later.");
}
```

---

### How `@Retry` Works — Under the Hood

`@Retry` is also a Spring AOP proxy annotation. When the annotated method throws an exception, Resilience4j **re-invokes the same method** up to `max-attempts` times before giving up and calling the fallback.

```
Call 1 → fails → wait 500ms
Call 2 → fails → wait 500ms
Call 3 → fails → fallback called
```

**Step-by-step flow for `publishEmployeeCreated()`**:

1. `UserRegisteredListener` calls `eventPublisher.publishEmployeeCreated(event)`
2. `@Retry` proxy intercepts the call
3. Calls real `publishEmployeeCreated()` — tries `rabbitTemplate.convertAndSend()`
4. If RabbitMQ is temporarily unavailable → `AmqpException` thrown
5. Resilience4j waits 500ms, then retries (attempt 2)
6. Still fails → waits 500ms, retries (attempt 3)
7. Still fails → calls `publishFallback(event, throwable)` — logs the error and gives up

**Critical constraint — `@Retry` must be on a separate Spring bean**:

Spring AOP works through **proxies**. When a class calls its own method (`this.someMethod()`), it bypasses the proxy — the annotation is ignored. This is called the **self-invocation problem**.

```java
// WRONG — @Retry is ignored because this.publishEmployeeCreated() bypasses the proxy
@Service
public class EmployeeService {
    @Retry(name = "rabbitmq-publish")
    private void publishEmployeeCreated(EmployeeCreatedEvent event) { ... }

    public Employee createEmployee(...) {
        employeeRepository.save(emp);
        publishEmployeeCreated(event);  // self-invocation — proxy bypassed!
    }
}
```

```java
// CORRECT — separate bean, calls go through the proxy
@Component
public class EmployeeEventPublisher {
    @Retry(name = "rabbitmq-publish", fallbackMethod = "publishFallback")
    public void publishEmployeeCreated(EmployeeCreatedEvent event) {
        rabbitTemplate.convertAndSend(...);
    }
    private void publishFallback(EmployeeCreatedEvent event, Throwable t) {
        log.error("Failed to publish after retries. employeeId={}", event.getEmployeeId());
    }
}

@Service
public class EmployeeService {
    @Autowired EmployeeEventPublisher eventPublisher;  // injected proxy

    public Employee createEmployee(...) {
        employeeRepository.save(emp);
        eventPublisher.publishEmployeeCreated(event);  // goes through proxy → @Retry works
    }
}
```

**Why not put `@Retry` on `createEmployee()` directly?**

If `createEmployee()` is retried, it re-runs `employeeRepository.save()` too. On the second attempt, the email already exists → `DataIntegrityViolationException`. By extracting only the publish call into `EmployeeEventPublisher`, `@Retry` retries **only the RabbitMQ send**, never the DB save.

---

### `@CircuitBreaker` vs `@Retry` — When to Use Each

| Situation | Use |
|-----------|-----|
| Calling another microservice via Feign | `@CircuitBreaker` — stops hammering a dead service |
| Publishing to message broker (transient failure) | `@Retry` — broker usually recovers in milliseconds |
| Both together (Feign call that might flicker) | `@CircuitBreaker` wraps `@Retry` — retry a few times, then open circuit |
| Limiting concurrent access to a resource | `@Bulkhead` |

In this project:
- **Leave Service** uses `@CircuitBreaker` on Feign calls to Employee Service (synchronous, cross-service)
- **Employee Service** uses `@Retry` on RabbitMQ publish (async, transient broker hiccup)
- Both services use `@Bulkhead` on read endpoints (limit threads on high-traffic GET calls)

### Circuit Breaker Configuration

```properties
# leave-service application.properties

# Name "employee-service" matches the @CircuitBreaker(name=...) annotation
resilience4j.circuitbreaker.instances.employee-service.sliding-window-size=5
# Consider last 5 calls when computing failure rate

resilience4j.circuitbreaker.instances.employee-service.failure-rate-threshold=50
# Open circuit if 50% of last 5 calls fail

resilience4j.circuitbreaker.instances.employee-service.wait-duration-in-open-state=10s
# Stay OPEN for 10s, then transition to HALF_OPEN

resilience4j.circuitbreaker.instances.employee-service.permitted-number-of-calls-in-half-open-state=3
# Allow 3 test calls in HALF_OPEN state

resilience4j.circuitbreaker.instances.employee-service.ignore-exceptions=\
    java.lang.SecurityException,jakarta.persistence.EntityNotFoundException,...
# These exceptions are NOT counted as failures (they're business logic, not infra failures)

resilience4j.timelimiter.instances.employee-service.timeout-duration=3s
# Feign calls time out after 3s
```

### @CircuitBreaker Usage

```java
@CircuitBreaker(name = "employee-service", fallbackMethod = "approveLeaveServiceUnavailable")
@Transactional
public LeaveApplicationResponse approveLeave(String id, ApprovalRequest approval, String managerId) {
    // ... calls employeeClient.getEmployee() internally ...
}

// Fallback — called when circuit is OPEN or call fails
private LeaveApplicationResponse approveLeaveServiceUnavailable(
        String id, ApprovalRequest approval, String managerId, Throwable t) {
    // Re-throw business exceptions (they shouldn't trigger the circuit breaker)
    if (t instanceof SecurityException se) throw se;
    if (t instanceof EntityNotFoundException nfe) throw nfe;
    if (t instanceof IllegalStateException ise) throw ise;
    // For infrastructure failures, return user-friendly error
    throw new RuntimeException("Employee Service is currently unavailable. Try again later.");
}
```

**Critical design**: The fallback re-throws business exceptions. Why? If Alice is not Charlie's manager, that's a `SecurityException` — a valid business rule violation, not an infrastructure failure. The circuit breaker `ignore-exceptions` config also handles this at the framework level.

### @Bulkhead — Concurrency Limiter

```java
// employee-service application.properties
resilience4j.bulkhead.instances.employee-read.max-concurrent-calls=20
resilience4j.bulkhead.instances.employee-read.max-wait-duration=500ms

// In EmployeeService:
@Bulkhead(name = "employee-read", type = Bulkhead.Type.SEMAPHORE)
public Page<EmployeeResponse> getAllEmployees(int page, int size) { ... }
```

**Bulkhead Types**:
- `SEMAPHORE` — limits concurrent threads (synchronous calls)
- `THREADPOOL` — isolates calls in a separate thread pool (for async)

### @Retry — Automatic Retry

```java
// employee-service application.properties
resilience4j.retry.instances.rabbitmq-publish.max-attempts=3
resilience4j.retry.instances.rabbitmq-publish.wait-duration=500ms

// In EmployeeEventPublisher:
@Retry(name = "rabbitmq-publish", fallbackMethod = "publishFallback")
public void publishEmployeeCreated(EmployeeCreatedEvent event) {
    rabbitTemplate.convertAndSend(...);
}
```

### Actuator — Monitoring Circuit Breakers

```properties
management.endpoints.web.exposure.include=health,info,circuitbreakers,bulkheads
management.health.circuitbreakers.enabled=true
management.health.bulkheads.enabled=true
```

Access `GET /actuator/health` to see circuit breaker state:
```json
{
  "components": {
    "circuitBreakers": {
      "details": {
        "employee-service": {
          "state": "CLOSED",
          "failureRate": "20%"
        }
      }
    }
  }
}
```

---

### Quick Revision — Resilience4j

| Annotation | Config key | Purpose |
|-----------|-----------|---------|
| `@CircuitBreaker` | `resilience4j.circuitbreaker.instances.<name>` | Open/close circuit on failure threshold |
| `@Bulkhead(type=SEMAPHORE)` | `resilience4j.bulkhead.instances.<name>` | Limit concurrent calls |
| `@Retry` | `resilience4j.retry.instances.<name>` | Auto-retry on exception |

Circuit breaker states: `CLOSED` (normal) → `OPEN` (failing fast) → `HALF_OPEN` (probing) → `CLOSED`

`ignore-exceptions` = business exceptions that should NOT trip the breaker

`spring.cloud.openfeign.circuitbreaker.enabled=true` — required to integrate Feign with Resilience4j CB

---

<div style="page-break-before: always;"></div>

## 11. Authentication & Authorization (JWT)

### Authentication vs Authorization — Interview Definition

> **Authentication** = *"Who are you?"* — verifying identity. In this system, `POST /api/auth/login` authenticates the user with email + BCrypt password check, then issues a JWT.
>
> **Authorization** = *"What are you allowed to do?"* — verifying permissions. The Gateway validates the JWT and injects `X-User-Role`. Downstream controllers check this header: only `MANAGER` can approve leaves, only the owner can cancel their own leave.

**How the security model works in this system:**
1. **Auth Service** — the only service that validates passwords and issues JWTs
2. **API Gateway** — the only service that validates JWT signatures; all other services trust the injected headers
3. **Downstream services** — read `X-User-Id` / `X-User-Role` headers; no JWT library needed
4. **`jwt.secret`** is shared between Auth and Gateway — Auth signs with it, Gateway verifies with it

**Key interview points about the JWT flow:**
- **`@EnableWebSecurity`** — activates Spring Security's web filter chain in Auth Service
- **`csrf().disable()`** — REST APIs use stateless tokens (JWT); CSRF attacks require session cookies, so CSRF protection is unnecessary
- **`SessionCreationPolicy.STATELESS`** — no `HttpSession` is created; every request must carry its own JWT
- **`BCryptPasswordEncoder.matches(raw, hash)`** hashes the raw input and compares — it never decrypts; BCrypt is a one-way function
- **`permitAll()` on `/api/auth/**`** — login and signup must be public; all other paths require a valid token validated by the gateway

---

### JWT Overview

**JWT (JSON Web Token)** is a compact, URL-safe token with 3 parts separated by `.`:
```
eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI...eyJlbWFpbCI6ImFsaWNlQGNvbXBhbnkuY29tIn0.SIGNATURE
      Header                        Payload                                        Signature
```

### Token Generation (Auth Service)

```java
@Service
public class JwtService {

    @Value("${jwt.secret}")
    private String secret;        // shared secret key — same in gateway + auth service

    @Value("${jwt.expiration-ms}")
    private long expirationMs;    // 86400000 = 24 hours

    private Key getSigningKey() {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);   // creates HMAC-SHA256 key
    }

    public String generateToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", user.getRole().name());
        claims.put("email", user.getEmail());

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(user.getId().toString())    // "sub" claim = user UUID
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(getSigningKey(), SignatureAlgorithm.HS256)
                .compact();   // builds the final "header.payload.signature" string
    }
}
```

### Token Validation (Gateway)

```java
// JwtUtil.java in gateway:
public boolean isTokenValid(String token) {
    try {
        Jwts.parserBuilder()
            .setSigningKey(getSigningKey())
            .build()
            .parseClaimsJws(token);   // throws if expired, tampered, or wrong signature
        return true;
    } catch (Exception e) {
        return false;
    }
}
```

`parseClaimsJws()` does three things automatically:
1. Decodes the header and payload
2. Verifies the signature with `jwt.secret`
3. Checks that `exp` (expiry) is in the future

### Full Authentication Flow

```
┌─────────────────────────────────────────────────────────────────┐
│                    Authentication Flow                          │
│                                                                 │
│  1. POST /api/auth/login { email, password }                   │
│         │                                                       │
│         ▼  (bypasses JWT filter — /api/auth/** is whitelisted) │
│     Auth Service                                                │
│         │ BCrypt.matches(password, storedHash)                  │
│         │ Jwts.builder().signWith(HS256).compact()              │
│         ▼                                                       │
│     Returns: { token: "eyJ...", userId, role, email }          │
│                                                                 │
│  2. Client stores token, sends on subsequent requests:          │
│     Authorization: Bearer eyJ...                               │
│                                                                 │
│  3. API Gateway JwtAuthenticationFilter:                       │
│     ├── path = /api/auth/** → chain.filter() (pass through)    │
│     ├── no header → 401 Unauthorized                           │
│     ├── invalid/expired → 401 Unauthorized                     │
│     └── valid → mutate request, add headers:                   │
│            X-User-Id:    e1a2b3c4-...03                        │
│            X-User-Role:  EMPLOYEE                              │
│            X-User-Email: charlie@company.com                   │
│                                                                 │
│  4. Downstream Service (Leave/Employee/Notification):           │
│     @RequestHeader("X-User-Id") String userId                  │
│     @RequestHeader("X-User-Role") String role                  │
│     → No JWT library needed — headers are trusted inputs       │
└─────────────────────────────────────────────────────────────────┘
```

### Authorization Pattern — Role Checks

```java
// Pattern used across all downstream controllers:

@GetMapping
public ResponseEntity<ApiResponse<Page<EmployeeResponse>>> getAllEmployees(
        @RequestHeader("X-User-Role") String role) {
    if (!"MANAGER".equals(role)) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("Access denied"));
    }
    // proceed with manager-only operation
}

@GetMapping("/me")
public ResponseEntity<ApiResponse<EmployeeResponse>> getMyProfile(
        @RequestHeader("X-User-Id") String userId) {
    // No role check — anyone can see their own profile
    return ResponseEntity.ok(...);
}
```

### Security Configuration (Auth Service)

```java
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())           // no CSRF for REST APIs
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/auth/login", "/h2-console/**", "/actuator/**").permitAll()
                .anyRequest().permitAll()
            )
            .headers(headers -> headers.frameOptions(frame -> frame.disable())); // H2 console
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();   // adaptive hashing — default cost=10
    }
}
```

### JWT Secret Sharing

The same `jwt.secret` must be in **both** `auth-service` and `api-gateway`. Auth signs with it, Gateway validates with it.

```yaml
# docker-compose.yml
auth-service:
  environment:
    JWT_SECRET: mySecretKey256BitsLongForHS256Algorithm!

api-gateway:
  environment:
    JWT_SECRET: mySecretKey256BitsLongForHS256Algorithm!
```

```properties
# application.properties in both services:
jwt.secret=${JWT_SECRET:mySecretKey256BitsLongForHS256Algorithm!}
```

### Roles and Permissions Summary

| Endpoint Pattern | EMPLOYEE | MANAGER |
|----------------|----------|---------|
| `GET /api/employees` | ❌ | ✅ |
| `GET /api/employees/me` | ✅ | ✅ |
| `GET /api/employees/{id}` (own) | ✅ | ✅ |
| `POST /api/employees` | ❌ | ✅ |
| `POST /api/leaves` | ✅ | ❌ |
| `PUT /api/leaves/{id}/approve` | ❌ | ✅ |
| `GET /api/leaves/team` | ❌ | ✅ |
| `GET /api/notifications/me` | ✅ | ✅ |

---

### Quick Revision — Auth & JWT

| Concept | Implementation |
|---------|---------------|
| Token signing | `signWith(Keys.hmacShaKeyFor(secret), HS256)` |
| Token expiry | `setExpiration(new Date(now + 86400000))` — 24h |
| Token claims | `sub` = userId, `role`, `email` |
| Gateway validation | `Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token)` |
| Header injection | `request.mutate().header("X-User-Id", ...).build()` |
| BCrypt | `passwordEncoder.matches(raw, encoded)` — never decrypts |
| Stateless | `SessionCreationPolicy.STATELESS` — no server sessions |

---

<div style="page-break-before: always;"></div>

## 12. OpenFeign — Synchronous Inter-Service Calls

### What is OpenFeign? — Interview Definition

> **OpenFeign** (Spring Cloud OpenFeign) is a **declarative REST client**. You define an interface with Spring MVC annotations (`@GetMapping`, `@PathVariable`, `@RequestHeader`), and Spring generates the actual HTTP implementation at runtime. You call it like a plain Java method — Feign handles the HTTP request, response deserialization, load balancing, and circuit breaker integration transparently.

**Feign vs RestTemplate — Interview Comparison:**

| | Feign | RestTemplate |
|-|-------|-------------|
| **Style** | Declarative — just an interface | Programmatic — you write the HTTP call |
| **Boilerplate** | None — annotations do all the work | High — you build URI, handle response |
| **Eureka integration** | Automatic via `name` field | Needs `@LoadBalanced` annotation |
| **Circuit Breaker** | Automatic with `fallback` class | Manual wrapping |
| **When to use** | Service-to-service REST calls | Legacy code, more control needed |

**How Feign resolves the service address:**
```
@FeignClient(name = "employee-service")
               │
               ▼
Feign asks Eureka: "where is employee-service?"
               │
               ▼
Gets IP: 172.17.0.5:8082
               │
               ▼
Makes real HTTP call: GET http://172.17.0.5:8082/api/employees/{id}
```

**Key interview points:**
- **`@EnableFeignClients`** on the main class is mandatory — without it, `@FeignClient` interfaces are not proxied
- **`name` in `@FeignClient`** must match exactly the `spring.application.name` of the target service (case-insensitive)
- **Feign bypasses the Gateway** — inter-service calls go directly to the target; headers (`X-User-Id`, `X-User-Role`) must be passed manually as `@RequestHeader` parameters
- **`spring.cloud.openfeign.circuitbreaker.enabled=true`** wires Feign with Resilience4j; when the CB is OPEN, the `fallback` class method is called instead

---

### What is Feign?
Feign is a **declarative HTTP client**. You define an interface with Spring MVC annotations, and Feign generates the implementation that makes real HTTP calls. Combined with Eureka, it automatically discovers the target service.

### Setup

```java
// LeaveServiceApplication.java
@EnableFeignClients   // REQUIRED — scans @FeignClient interfaces and generates proxies
public class LeaveServiceApplication { ... }
```

```properties
# Enable circuit breaker integration with Feign
spring.cloud.openfeign.circuitbreaker.enabled=true
```

### Feign Client Interface

```java
@FeignClient(name = "employee-service",    // must match spring.application.name of target
             fallback = EmployeeClientFallback.class)
public interface EmployeeClient {

    // Maps exactly like a Spring MVC controller method — Feign calls this endpoint
    @GetMapping("/api/employees/{id}")
    ApiResponse<EmployeeResponse> getEmployee(
            @PathVariable("id") String id,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String userRole);

    @GetMapping("/api/employees/team/{managerId}")
    ApiResponse<List<EmployeeResponse>> getTeamMembers(
            @PathVariable("managerId") String managerId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String userRole);
}
```

**Why pass `X-User-Id` and `X-User-Role` headers?** The Employee Service controller reads these headers for authorization. When Leave Service calls Employee Service directly (Feign bypasses the gateway), it must manually pass these headers.

### Fallback Class

```java
@Component   // must be a Spring bean to be auto-wired into the Feign proxy
public class EmployeeClientFallback implements EmployeeClient {

    @Override
    public ApiResponse<EmployeeResponse> getEmployee(
            String id, String userId, String userRole) {
        log.warn("Employee service circuit breaker triggered for employee id: {}", id);
        return null;   // null signals caller that service is unavailable
    }

    @Override
    public ApiResponse<List<EmployeeResponse>> getTeamMembers(
            String managerId, String userId, String userRole) {
        log.warn("Circuit breaker triggered for getTeamMembers, managerId: {}", managerId);
        return null;
    }
}
```

### How Feign + Eureka Works

```
Feign detects @FeignClient(name = "employee-service")
    │
    ▼
DiscoveryClient queries Eureka for "employee-service" instances
    │
    ▼
Gets: http://172.17.0.5:8082  (container IP from Eureka registry)
    │
    ▼
Makes HTTP GET http://172.17.0.5:8082/api/employees/{id}
    │
    ▼
Deserializes response body to ApiResponse<EmployeeResponse>
```

### Call in Service Layer

```java
// In LeaveApplicationService.approveLeave():
@CircuitBreaker(name = "employee-service", fallbackMethod = "approveLeaveServiceUnavailable")
@Transactional
public LeaveApplicationResponse approveLeave(String id, ApprovalRequest approval, String managerId) {

    // Feign call — looks like a normal Java method call!
    ApiResponse<EmployeeResponse> empResponse = employeeClient.getEmployee(
            app.getEmployeeId().toString(), managerId, "MANAGER");

    if (empResponse == null || empResponse.getData() == null) {
        throw new RuntimeException("Employee service unavailable.");
    }

    EmployeeResponse employee = empResponse.getData();
    if (!employee.getManagerId().toString().equals(managerId)) {
        throw new SecurityException("You are not the manager of this employee");
    }
    // ...
}
```

---

### Quick Revision — OpenFeign

| Concept | Detail |
|---------|--------|
| `@EnableFeignClients` | Required in main class |
| `@FeignClient(name=...)` | Name = `spring.application.name` of target |
| `fallback=...` | Activated when CB is OPEN or call fails |
| `@PathVariable`, `@RequestHeader` | Same annotations as Spring MVC |
| Eureka integration | Resolves `name` to actual IP via service registry |
| `spring.cloud.openfeign.circuitbreaker.enabled=true` | Integrates CB with Feign |

---

<div style="page-break-before: always;"></div>

## 13. Docker Compose & Deployment

### What is Docker? What is Docker Compose? — Interview Definitions

> **Docker** is a **containerization platform** that packages an application and all its dependencies (JRE, config files, libraries) into a **container** — a lightweight, portable, self-contained unit that runs identically on any machine. Unlike VMs, containers share the host OS kernel, making them much faster to start and more resource-efficient.

> **Docker Compose** is a tool for defining and running **multi-container applications**. You describe all services, networks, volumes, and environment variables in a single `docker-compose.yml` file and start the entire system with `docker-compose up`.

**Container vs VM — Interview Comparison:**

| | Container (Docker) | Virtual Machine |
|-|-------------------|----------------|
| **Isolation** | Process-level (shared OS kernel) | Full OS-level |
| **Startup** | Seconds | Minutes |
| **Size** | Megabytes | Gigabytes |
| **Resource** | Lightweight | Heavy |
| **Portability** | Runs anywhere Docker is installed | Depends on hypervisor |

**Key Docker concepts used in this project:**

| Concept | Purpose |
|---------|---------|
| **Multi-stage Dockerfile** | Stage 1 builds with Maven + JDK; Stage 2 runs with only JRE → smaller image |
| **`depends_on` + `service_healthy`** | Ensures startup order: RabbitMQ → Eureka → services → Gateway |
| **Docker bridge network** | All containers share one network; communicate by service name (not `localhost`) |
| **Named volumes** | `elasticsearch-data` persists log data across `docker-compose down` restarts |
| **`${ENV_VAR:default}`** | Spring reads env var from Docker Compose `environment:` section; falls back to default in local dev |

**Key interview points:**
- **`RABBITMQ_HOST: rabbitmq`** (not `localhost`) — inside a Docker network, containers find each other by **service name**, not by `localhost`
- **`condition: service_healthy`** — waits for the healthcheck to pass (not just the process to start); prevents race conditions where RabbitMQ port is open but broker isn't ready
- **Multi-stage build** — `COPY pom.xml` + `mvn dependency:go-offline` is a **separate Docker layer** cached unless `pom.xml` changes; source code changes don't re-download dependencies
- **Only the Gateway exposes port 8080** — all other services are internal, unreachable from outside the Docker network; this enforces the single-entry-point pattern

---

### Startup Order & Health Checks

```yaml
version: '3.8'

services:
  rabbitmq:
    image: rabbitmq:3-management         # includes management UI on :15672
    container_name: rabbitmq
    ports:
      - "5672:5672"                       # AMQP
      - "15672:15672"                     # Management UI
    environment:
      RABBITMQ_DEFAULT_USER: guest
      RABBITMQ_DEFAULT_PASS: guest
    healthcheck:
      test: ["CMD", "rabbitmq-diagnostics", "ping"]
      interval: 10s
      timeout: 5s
      retries: 10
    networks:
      - lms-network

  eureka-server:
    build:
      context: ./eureka
      dockerfile: Dockerfile
    container_name: eureka-server
    ports:
      - "8761:8761"
    depends_on:
      rabbitmq:
        condition: service_healthy    # waits until RabbitMQ passes healthcheck
    healthcheck:
      test: ["CMD", "wget", "-qO-", "http://localhost:8761/actuator/health"]
      interval: 15s
      retries: 10
    networks:
      - lms-network

  auth-service:
    build:
      context: ./auth
      dockerfile: Dockerfile
    environment:
      JWT_SECRET: mySecretKey256BitsLongForHS256Algorithm!
      RABBITMQ_HOST: rabbitmq            # Docker service name (not localhost!)
      RABBITMQ_USER: guest
      RABBITMQ_PASS: guest
      EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: http://eureka-server:8761/eureka/
    depends_on:
      eureka-server:
        condition: service_healthy
      rabbitmq:
        condition: service_healthy
    networks:
      - lms-network

  api-gateway:
    build:
      context: ./gateway
      dockerfile: Dockerfile
    ports:
      - "8080:8080"                     # ONLY gateway is exposed!
    environment:
      JWT_SECRET: mySecretKey256BitsLongForHS256Algorithm!
      EUREKA_CLIENT_SERVICEURL_DEFAULTZONE: http://eureka-server:8761/eureka/
    depends_on:
      eureka-server:
        condition: service_healthy
      auth-service:
        condition: service_started
      employee-service:
        condition: service_started
      leave-service:
        condition: service_started
      notification-service:
        condition: service_started
    networks:
      - lms-network

networks:
  lms-network:
    driver: bridge           # all containers share this network
```

### Startup Order

```
rabbitmq (healthcheck)
    └─► eureka-server (healthcheck)
          ├─► auth-service
          ├─► employee-service (publishes EmployeeCreatedEvents on startup DataSeeder)
          ├─► leave-service (consumes EmployeeCreatedEvents → init balances)
          ├─► notification-service
          └─► api-gateway (last — depends on all services started)
```

**Why RabbitMQ before Eureka?** Services try to connect to RabbitMQ on startup. If RabbitMQ isn't ready, they fail. By using `service_healthy` for RabbitMQ, we ensure the broker is ready before any service starts.

**Why `RABBITMQ_HOST: rabbitmq`?** Inside a Docker network, containers communicate by service name (not localhost). `spring.rabbitmq.host=${RABBITMQ_HOST:localhost}` picks up `rabbitmq` from the environment in Docker, or falls back to `localhost` in local dev.

### Dockerfile — Multi-Stage Build (same for all services)

```dockerfile
# Stage 1: Build
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B    # cache dependencies layer separately
COPY src ./src
RUN mvn package -DskipTests

# Stage 2: Run
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
```

**Multi-stage build benefits**:
- Final image only contains the JRE (not full JDK + Maven)
- Much smaller image size
- Dependency caching: `COPY pom.xml` + `mvn dependency:go-offline` is a separate layer; only re-runs if pom.xml changes

### Running the System

```bash
# Start all services (first time builds all images)
docker-compose up --build

# Start in background
docker-compose up --build -d

# View logs
docker-compose logs -f leave-service

# Stop
docker-compose down

# Stop and remove volumes
docker-compose down -v
```

---

### Quick Revision — Docker Compose

| Concept | Detail |
|---------|--------|
| `condition: service_healthy` | Waits for healthcheck to pass before starting dependent service |
| `depends_on` | Controls startup order |
| `RABBITMQ_HOST: rabbitmq` | Use Docker service name (not localhost) for inter-container communication |
| Multi-stage Dockerfile | Separate build/run stages → smaller final image |
| `bridge` network | All containers share one network, communicate by service name |
| `depends_on` for gateway | Lists all upstream services — gateway starts last |

---

<div style="page-break-before: always;"></div>

## 14. Cross-Cutting Concerns

### What are Cross-Cutting Concerns? — Interview Definition

> **Cross-cutting concerns** are aspects of a system that affect **multiple layers or services** and cannot be cleanly isolated into a single module. Examples: logging, error handling, security, distributed tracing, health monitoring. In this system, these are implemented consistently across all 6 microservices.

**Cross-cutting concerns in this project:**

| Concern | Solution | Why it matters |
|---------|---------|----------------|
| **Uniform API responses** | `ApiResponse<T>` wrapper + `@RestControllerAdvice` | Clients always get `{ success, message, data, timestamp }` |
| **Centralized error handling** | `@RestControllerAdvice` + `@ExceptionHandler` | No try-catch in every controller |
| **Distributed tracing** | `micrometer-tracing-bridge-brave` | One `traceId` follows a request across all services |
| **Health monitoring** | Spring Boot Actuator `/actuator/health` | Docker healthchecks and monitoring use this endpoint |
| **Race condition protection** | `@Version` on `LeaveBalance` | Prevents double-spend on leave balance under concurrent load |
| **Startup data** | `CommandLineRunner` in `DataSeeder` | Seed test users/employees automatically on startup |

**Key interview points:**
- **`@RestControllerAdvice`** = `@ControllerAdvice` + `@ResponseBody` — intercepts exceptions from any `@RestController` and maps them to HTTP responses globally; no try-catch blocks in controllers
- **`@ExceptionHandler(Exception.class)`** — catch-all fallback; returns 500 with a safe error message so stack traces are never leaked to the client
- **`micrometer-tracing-bridge-brave`** — adds `traceId` and `spanId` to every log line via MDC (Mapped Diagnostic Context); when one request flows through 3 services, all 3 share the same `traceId`
- **`@Version` (optimistic locking)** vs **pessimistic locking:** Optimistic locking is preferred in read-heavy systems — no database row locks held; only the write fails with an exception if a conflict occurs
- **`spring.jpa.hibernate.ddl-auto=create-drop`** — drops and recreates the schema on every startup (development only); use `validate` in production

---

### Standard API Response Wrapper

Every service returns responses in the same `ApiResponse<T>` structure:

```java
public class ApiResponse<T> {
    private boolean success;
    private String message;
    private T data;
    private LocalDateTime timestamp;

    public static <T> ApiResponse<T> success(String message, T data) {
        return new ApiResponse<>(true, message, data);
    }

    public static <T> ApiResponse<T> error(String message) {
        return new ApiResponse<>(false, message, null);
    }
}
```

Response example:
```json
{
  "success": true,
  "message": "Leave application submitted",
  "data": { "id": "...", "status": "PENDING", "leaveType": "CASUAL", ... },
  "timestamp": "2026-05-22T14:30:00"
}
```

### Global Exception Handler (all services)

```java
@RestControllerAdvice    // applied globally to all @RestController classes
public class GlobalExceptionHandler {

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadCredentials(BadCredentialsException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(EntityNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(InsufficientLeaveBalanceException.class)
    public ResponseEntity<ApiResponse<Void>> handleInsufficientBalance(InsufficientLeaveBalanceException ex) {
        return ResponseEntity.badRequest().body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGeneric(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("Internal server error: " + ex.getMessage()));
    }
}
```

**`@RestControllerAdvice`** = `@ControllerAdvice` + `@ResponseBody`. It intercepts exceptions thrown from any controller and maps them to HTTP responses. This centralizes error handling without try-catch blocks in every controller.

### Distributed Tracing

```xml
<!-- pom.xml — in all services -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>
```

**Micrometer Tracing with Brave** adds a `traceId` and `spanId` to each request. When a request flows through Gateway → Leave Service → Employee Service, all three share the same `traceId` in logs, making debugging multi-service flows possible.

### Spring Boot Actuator

```properties
management.endpoints.web.exposure.include=health,info
```

`GET /actuator/health` returns:
```json
{ "status": "UP" }
```

Used by Docker Compose healthchecks and monitoring systems.

### H2 In-Memory Database

All services use H2 for simplicity:
```properties
spring.datasource.url=jdbc:h2:mem:authdb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
spring.jpa.hibernate.ddl-auto=create-drop   # recreates schema on startup
```

**Important — Docker remote connection fix**: When running inside Docker, the browser connects from outside the container. H2 treats this as a "remote connection" and blocks it by default. Add this property to all services:

```properties
spring.h2.console.settings.web-allow-others=true
```

Without this, you get: *"Sorry, remote connections ('webAllowOthers') are disabled on this server."*

### H2 Console Access URLs

| Service | Console URL | JDBC URL | Username | Password |
|---------|------------|----------|----------|----------|
| Auth Service | `http://localhost:8081/h2-console` | `jdbc:h2:mem:authdb` | `sa` | *(empty)* |
| Employee Service | `http://localhost:8082/h2-console` | `jdbc:h2:mem:employeedb` | `sa` | *(empty)* |
| Leave Service | `http://localhost:8083/h2-console` | `jdbc:h2:mem:leavedb` | `sa` | *(empty)* |
| Notification Service | `http://localhost:8084/h2-console` | `jdbc:h2:mem:notificationdb` | `sa` | *(empty)* |

**For production**: Replace with PostgreSQL and change `ddl-auto=validate`.

### Key Annotations Reference Table

| Annotation | Layer | Description |
|-----------|-------|-------------|
| `@SpringBootApplication` | Main | Combines @Configuration, @ComponentScan, @EnableAutoConfiguration |
| `@EnableEurekaServer` | Eureka main | Activates service registry |
| `@EnableDiscoveryClient` | All services | Registers with Eureka |
| `@EnableFeignClients` | Leave main | Enables Feign proxy generation |
| `@EnableWebSecurity` | Auth config | Activates Spring Security |
| `@RestController` | Controllers | REST controller with JSON responses |
| `@RequestMapping` | Controllers | Base URL path |
| `@RestControllerAdvice` | Exception handler | Global exception handling |
| `@FeignClient` | Feign interface | Declares a REST client |
| `@RabbitListener` | Listeners | Subscribe to RabbitMQ queue |
| `@CircuitBreaker` | Services | Resilience4j circuit breaker |
| `@Bulkhead` | Services | Concurrent call limiter |
| `@Retry` | Services | Auto-retry on exception |
| `@Transactional` | Services | DB transaction boundary |
| `@Entity` | Domain | JPA entity (mapped to DB table) |
| `@Enumerated(STRING)` | Entity | Store enum as string |
| `@Version` | Entity | JPA optimistic locking |
| `@PrePersist` | Entity | Lifecycle hook before INSERT |
| `@GeneratedValue(UUID)` | Entity | Auto-generate UUID primary key |
| `@Query` | Repository | Custom JPQL query |
| `@Component` | Beans | Generic Spring bean |
| `CommandLineRunner` | Seeders | Runs after context loads |

---

### Quick Revision — Cross-Cutting

| Concern | Solution |
|---------|---------|
| Uniform error responses | `ApiResponse<T>` + `@RestControllerAdvice` |
| Request tracing | `micrometer-tracing-bridge-brave` (same traceId across services) |
| Health monitoring | `spring-boot-starter-actuator` + `/actuator/health` |
| Race conditions on balance | `@Version` (optimistic locking) on `LeaveBalance` |
| Startup data | `CommandLineRunner` in `DataSeeder` |
| Database (dev) | H2 in-memory, `create-drop` DDL |
| Database (prod) | Replace H2 with PostgreSQL, `ddl-auto=validate` |

---

<div style="page-break-before: always;"></div>

## 15. Centralized Logging — ELK Stack

### What is Elasticsearch?

**Elasticsearch** is a distributed **search and analytics engine** built on top of Apache Lucene. Think of it as a database that is optimized not for transactional queries but for **full-text search, filtering, and aggregation** over large volumes of data.

In the context of logging:
- Every log line from every service is stored as a **JSON document** inside Elasticsearch
- Each document is automatically **indexed** — meaning every field (`level`, `service`, `message`, `traceId`) becomes instantly searchable
- It organizes documents into **indices** (like tables in a database). We create one index per service per day: `lms-auth-service-2026.05.23`
- It exposes a **REST API** on port `9200` — you can query it with plain HTTP

```
Elasticsearch is to logs what a database is to records —
except it's built for search speed, not write consistency.

Index = lms-auth-service-2026.05.23
  ├── Document 1: { "level":"INFO",  "service":"auth-service", "message":"Login success", "traceId":"abc" }
  ├── Document 2: { "level":"ERROR", "service":"auth-service", "message":"Bad credentials", "traceId":"def" }
  └── Document 3: { "level":"INFO",  "service":"auth-service", "message":"User registered", "traceId":"ghi" }

Query: GET /lms-auth-service-*/_search?q=level:ERROR
→ Returns all error logs from auth-service across all days instantly
```

**Key Elasticsearch concepts used here**:
| Term | Meaning |
|------|---------|
| **Index** | A collection of documents — like a table. One per service per day |
| **Document** | One log event stored as JSON |
| **Mapping** | Schema of a document (auto-inferred from JSON fields) |
| **Shard** | Internal division for performance — transparent in single-node mode |
| **Single-node mode** | `discovery.type=single-node` — no cluster needed for dev |

---

### What is Logstash?

**Logstash** is a **data ingestion pipeline** — it collects, transforms, and ships data from one place to another. It is the "middle layer" of the ELK stack.

In the context of logging:
- It **listens on TCP port 5000** for incoming log data from the Spring Boot services
- It **parses and enriches** each log event (e.g., promoting the app's own timestamp to `@timestamp`, adding an `environment` field)
- It **forwards** the processed event to Elasticsearch

```
Input               Filter                     Output
───────────────     ──────────────────────     ──────────────────────
TCP :5000           • Parse @timestamp         Elasticsearch :9200
json_lines codec    • Add environment=docker   index: lms-{service}-date
(receive JSON       • Remove redundant fields
 from Logback)
```

Logstash uses a **pipeline configuration file** (`logstash.conf`) with three mandatory sections:
```ruby
input  { ... }   # WHERE to receive data from
filter { ... }   # HOW to transform data
output { ... }   # WHERE to send data to
```

**Why Logstash instead of writing directly to Elasticsearch?**
Services could write directly to Elasticsearch, but Logstash provides:
1. **Decoupling** — services don't need to know Elasticsearch's address or schema
2. **Transformation** — clean up fields, parse timestamps, add tags before storage
3. **Buffering** — if ES is slow, Logstash queues events (services don't block)
4. **Flexibility** — swap the output (e.g., send to S3 or a different DB) without touching service code

---

### What is Kibana?

**Kibana** is the **web-based visualization and query UI** for Elasticsearch. It connects directly to Elasticsearch and lets you:
- **Search** all logs with a query language (KQL — Kibana Query Language)
- **Filter** by any field: service name, log level, time range, traceId
- **Build dashboards** — charts of error rates, request volumes, response times
- **Discover** — the raw log explorer: scroll, filter, and inspect individual log documents

```
Kibana is to Elasticsearch what Workbench is to MySQL —
it's the human-facing UI on top of the storage engine.

http://localhost:5601
   └── Discover → search logs
   └── Dashboard → charts and graphs
   └── Dev Tools → run raw Elasticsearch queries
```

Kibana does **not store any data itself** — it is purely a read-only UI that talks to Elasticsearch over HTTP.

---

### How Elasticsearch, Logstash, and Kibana Relate

They form a **data pipeline** where each component has a single responsibility:

```
┌─────────────────────────────────────────────────────────────────────┐
│                         ELK Data Flow                               │
│                                                                     │
│  Spring Boot         Logstash            Elasticsearch    Kibana    │
│  Services            (Pipeline)          (Storage)        (UI)      │
│                                                                     │
│  auth-service ──┐                                                   │
│  leave-service ─┤                                                   │
│  employee-svc  ─┼──► TCP :5000 ──► filter/transform ──► :9200 ──► :5601 │
│  gateway       ─┤    json_lines    timestamp, tags      index      query │
│  notification  ─┤                                       search     chart │
│  eureka        ─┘                                       store      alert │
│                                                                     │
│  [PRODUCE]           [COLLECT+TRANSFORM]   [STORE+INDEX]  [QUERY]  │
└─────────────────────────────────────────────────────────────────────┘
```

| Component | Role | Analogy |
|-----------|------|---------|
| **Logstash** | Ingestion pipeline — collects, cleans, routes log data | Post office — receives parcels, sorts them, delivers to the right shelf |
| **Elasticsearch** | Storage + search engine — indexes and stores every log | Library + card catalog — stores every book and indexes every word |
| **Kibana** | Visualization UI — queries ES and renders results | Librarian's workstation — searches the catalog, shows you the books |

**The name "ELK"** comes from the first letters: **E**lasticsearch · **L**ogstash · **K**ibana. (The modern Elastic Stack also includes **Beats** — lightweight shippers — but this project uses Logback's TCP appender instead of Filebeat.)

**Startup dependency order**: Elasticsearch must be `healthy` before Logstash starts (Logstash needs to connect to ES on startup). Kibana also needs ES healthy to render its UI. Microservices need Logstash healthy so they can establish the TCP connection.

```
elasticsearch (must be UP first)
    ├─► logstash   (connects to ES on startup)
    └─► kibana     (connects to ES on startup)
          ↑
          └── microservices connect to logstash:5000
```

---

### Why Centralized Logging?

In a microservices system, application logs are scattered across 6+ containers. When debugging a failed leave approval, you need to correlate logs from the Gateway, Leave Service, and Employee Service — each in a different container. Centralized logging aggregates all logs into one searchable system.

```
Without ELK:                       With ELK:
docker logs auth-service            Kibana: search ALL services
docker logs leave-service   →       filter by traceId to follow
docker logs employee-service        a single request across 6 services
(3 terminals, no correlation)       (one dashboard, instant filter)
```

### ELK Stack Overview

| Component | Role | Port |
|-----------|------|------|
| **Elasticsearch** | Stores and indexes logs, enables full-text search | 9200 |
| **Logstash** | Receives logs from services, transforms them, ships to ES | 5000 (TCP), 9600 |
| **Kibana** | Web UI — query, visualize, and build dashboards | 5601 |

### Log Pipeline Architecture

```
Spring Boot Services
    │  (logback TCP appender, JSON format)
    ▼
Logstash :5000 (TCP input, json_lines codec)
    │  (filter: parse @timestamp, add environment field)
    ▼
Elasticsearch (index: lms-{service}-YYYY.MM.dd)
    │
    ▼
Kibana :5601 (Discover → filter by service, traceId, level)
```

**Why TCP instead of Filebeat?** Sending logs directly from Logback to Logstash over TCP is simpler for a containerized dev environment — no need to mount log files or run a Beats sidecar. The `LogstashTcpSocketAppender` handles buffering and reconnection automatically.

**Why JSON format?** Plain text logs require regex to parse. Logstash receives a pre-structured JSON object with all fields already named (`service`, `level`, `logger`, `message`, `traceId`), so no parsing configuration is needed — Elasticsearch indexes every field immediately.

---

### Docker Images Used

```yaml
elasticsearch:
  image: docker.elastic.co/elasticsearch/elasticsearch:8.12.0
  environment:
    - discovery.type=single-node      # single node for dev (no cluster setup)
    - xpack.security.enabled=false    # disable auth for dev simplicity
    - ES_JAVA_OPTS=-Xms512m -Xmx512m  # cap heap to avoid OOM on dev machine

logstash:
  image: docker.elastic.co/logstash/logstash:8.12.0
  environment:
    - LS_JAVA_OPTS=-Xms256m -Xmx256m

kibana:
  image: docker.elastic.co/kibana/kibana:8.12.0
  environment:
    - ELASTICSEARCH_HOSTS=http://elasticsearch:9200
```

**Why `discovery.type=single-node`?** Elasticsearch normally expects a cluster with multiple nodes. `single-node` tells ES it is the only node and skips cluster formation — essential for development.

**Why `xpack.security.enabled=false`?** ES 8.x enables security (TLS + auth) by default. Disabling it removes the need for certificates and user setup in a local dev environment. **Never disable in production.**

---

### Logstash Pipeline (`logstash/pipeline/logstash.conf`)

```ruby
input {
  tcp {
    port => 5000
    codec => json_lines   # each line from Logback is a JSON object
  }
}

filter {
  # Use the timestamp sent by Logback as the canonical @timestamp
  if [timestamp] {
    date {
      match => ["timestamp", "ISO8601"]
      target => "@timestamp"
    }
    mutate { remove_field => ["timestamp"] }
  }

  # Tag every document with the runtime environment
  mutate {
    add_field => { "environment" => "docker" }
  }
}

output {
  elasticsearch {
    hosts => ["http://elasticsearch:9200"]
    # One index per service per day: lms-auth-service-2026.05.23
    index => "lms-%{[service]}-%{+YYYY.MM.dd}"
  }
  # Also prints to Logstash stdout for debugging
  stdout { codec => json }
}
```

**Input section**: `json_lines` codec parses each newline-terminated JSON string sent over TCP. Each Spring Boot log event becomes one Elasticsearch document.

**Filter section**: The `date` filter promotes the application's own timestamp (accurate to milliseconds) to the `@timestamp` field that Elasticsearch uses for time-based sorting. Without this, `@timestamp` would be when Logstash received the message — potentially seconds off.

**Output section**: `lms-%{[service]}-%{+YYYY.MM.dd}` creates daily rolling indices. The `service` field comes from the `customFields` in `logback-spring.xml`. Example index names:
- `lms-auth-service-2026.05.23`
- `lms-leave-service-2026.05.23`
- `lms-notification-service-2026.05.23`

### Logstash Config (`logstash/config/logstash.yml`)

```yaml
http.host: "0.0.0.0"       # expose monitoring API on all interfaces
xpack.monitoring.enabled: false   # disable X-Pack monitoring (dev)
```

---

### Spring Boot Integration

#### 1. Maven Dependency (all services — `pom.xml`)

```xml
<!-- Logstash Logback Encoder — structured JSON logs for ELK stack -->
<dependency>
    <groupId>net.logstash.logback</groupId>
    <artifactId>logstash-logback-encoder</artifactId>
    <version>7.4</version>
</dependency>
```

`logstash-logback-encoder` provides the `LogstashTcpSocketAppender` and `LogstashEncoder` classes. It is compatible with Spring Boot 3.2.x / Logback 1.4.x.

#### 2. Logstash Host Property (all services — `application.properties`)

```properties
# Logstash (ELK centralized logging)
logstash.host=${LOGSTASH_HOST:localhost}
```

`${LOGSTASH_HOST:localhost}` reads the `LOGSTASH_HOST` environment variable. In Docker Compose, this is set to `logstash` (the service name). Locally, it defaults to `localhost` — if Logstash isn't running locally, the async appender silently buffers and eventually drops logs without crashing the app.

#### 3. Logback Configuration (`logback-spring.xml` — all services)

```xml
<?xml version="1.0" encoding="UTF-8"?>
<configuration>

    <!-- Read service name and Logstash host from Spring environment -->
    <springProperty name="APP_NAME" source="spring.application.name" defaultValue="lms-service"/>
    <springProperty name="LOGSTASH_HOST" source="logstash.host" defaultValue="localhost"/>

    <!-- ── Console Appender ──────────────────────────────────────────────── -->
    <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
        <encoder>
            <pattern>%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] %-5level [traceId=%X{traceId:-} spanId=%X{spanId:-}] %logger{36} - %msg%n</pattern>
        </encoder>
    </appender>

    <!-- ── Logstash TCP Appender ─────────────────────────────────────────── -->
    <appender name="LOGSTASH" class="net.logstash.logback.appender.LogstashTcpSocketAppender">
        <destination>${LOGSTASH_HOST}:5000</destination>
        <encoder class="net.logstash.logback.encoder.LogstashEncoder">
            <!-- Tag every log with service name — used in Logstash index pattern -->
            <customFields>{"service":"${APP_NAME}"}</customFields>
            <!-- Include trace/span IDs from micrometer-tracing for log correlation -->
            <includeMdcKeyName>traceId</includeMdcKeyName>
            <includeMdcKeyName>spanId</includeMdcKeyName>
        </encoder>
        <reconnectionDelay>10 seconds</reconnectionDelay>
        <keepAliveDuration>5 minutes</keepAliveDuration>
    </appender>

    <!-- ── Async Wrapper ────────────────────────────────────────────────── -->
    <!-- neverBlock=true: if queue is full, drop log instead of blocking     -->
    <appender name="ASYNC_LOGSTASH" class="ch.qos.logback.classic.AsyncAppender">
        <appender-ref ref="LOGSTASH"/>
        <queueSize>512</queueSize>
        <discardingThreshold>0</discardingThreshold>
        <neverBlock>true</neverBlock>
    </appender>

    <!-- Reduce noise from Eureka and Spring Cloud internals -->
    <logger name="com.netflix" level="WARN"/>
    <logger name="org.springframework.cloud.netflix" level="WARN"/>
    <logger name="com.sun.jersey" level="WARN"/>

    <root level="INFO">
        <appender-ref ref="CONSOLE"/>
        <appender-ref ref="ASYNC_LOGSTASH"/>
    </root>

</configuration>
```

**`<springProperty>`** — Logback's Spring Boot extension. It reads a value from Spring's `Environment` (which includes `application.properties` and OS environment variables). This is the correct way to pass Spring config to Logback — plain `${ENV_VAR}` in logback.xml reads from system properties only, not Spring's environment.

**`LogstashTcpSocketAppender`** — Maintains a persistent TCP connection to Logstash. If the connection drops (Logstash restarts), it reconnects automatically after `reconnectionDelay`. Logs during the disconnect are buffered in the async queue up to `queueSize=512`.

**`LogstashEncoder`** — Serializes each `ILoggingEvent` to a JSON object. The output includes: `@timestamp`, `level`, `logger_name`, `thread_name`, `message`, `stack_trace` (on exceptions), plus the `customFields` and MDC keys you configure.

**`AsyncAppender` with `neverBlock=true`** — The TCP send is done on a background thread. `neverBlock=true` means that if the 512-slot queue fills up (Logstash is slow), log events are silently dropped rather than blocking application threads. This preserves app throughput even if the logging pipeline is overloaded.

---

### Dockerfile Update (all services)

```dockerfile
# Stage 1: Build (unchanged)
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn package -DskipTests

# Stage 2: Run
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE <port>
ENV JAVA_OPTS=""
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
```

**`ENV JAVA_OPTS=""`** — Declares a default empty value. Docker Compose (or `docker run -e`) can override it to pass JVM flags without rebuilding the image. Example: `-e JAVA_OPTS="-Xmx512m -Dlogging.level.root=DEBUG"`.

**`sh -c "java $JAVA_OPTS -jar app.jar"`** — The shell form allows variable expansion. The exec form `["java", "-jar", "app.jar"]` is a JSON array and cannot expand shell variables.

---

### docker-compose.yml — ELK Services

```yaml
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:8.12.0
    container_name: elasticsearch
    environment:
      - discovery.type=single-node
      - xpack.security.enabled=false
      - ES_JAVA_OPTS=-Xms512m -Xmx512m
    ports:
      - "9200:9200"
    volumes:
      - elasticsearch-data:/usr/share/elasticsearch/data
    healthcheck:
      test: ["CMD-SHELL", "curl -s http://localhost:9200/_cluster/health | grep -q '\"status\":\"green\"\\|\"status\":\"yellow\"'"]
      interval: 15s
      timeout: 10s
      retries: 10
    networks:
      - lms-network

  logstash:
    image: docker.elastic.co/logstash/logstash:8.12.0
    container_name: logstash
    ports:
      - "5000:5000"    # TCP input from Spring Boot services
      - "9600:9600"    # Logstash monitoring API
    volumes:
      - ./logstash/pipeline:/usr/share/logstash/pipeline:ro
      - ./logstash/config/logstash.yml:/usr/share/logstash/config/logstash.yml:ro
    environment:
      - LS_JAVA_OPTS=-Xms256m -Xmx256m
    depends_on:
      elasticsearch:
        condition: service_healthy
    healthcheck:
      test: ["CMD-SHELL", "curl -s http://localhost:9600 | grep -q 'green\\|yellow'"]
      interval: 15s
      timeout: 10s
      retries: 10
    networks:
      - lms-network

  kibana:
    image: docker.elastic.co/kibana/kibana:8.12.0
    container_name: kibana
    ports:
      - "5601:5601"
    environment:
      - ELASTICSEARCH_HOSTS=http://elasticsearch:9200
    depends_on:
      elasticsearch:
        condition: service_healthy
    networks:
      - lms-network
```

**Startup order with ELK**:
```
elasticsearch (healthcheck)
    └─► logstash (healthcheck) ─────────────────────────┐
    └─► kibana                                           │
                                                         ▼
rabbitmq (healthcheck)                           all microservices
    └─► eureka-server (healthcheck)              depend on logstash
          └─► all microservices ─────────────────────────┘
```

**Volume `elasticsearch-data`**: Elasticsearch data is persisted in a named Docker volume. This means log data survives `docker-compose down` (use `docker-compose down -v` to also wipe logs).

---

### Updated Container Map

```
Client (Postman / Browser)
         │
         ▼  :8080
  ┌──────────────────────────────────┐
  │         API Gateway              │
  │  • JWT validation                │
  │  • Routes via Eureka             │
  │  • Logs → Logstash :5000         │
  └──┬──────────┬──────────┬────────┘
     │          │          │
     ▼ :8081    ▼ :8082    ▼ :8083    ▼ :8084
  Auth Svc  Employee Svc  Leave Svc  Notification Svc
     │          │              │           ▲
     │          └──────────────┴───────────┘
     │                 Async: RabbitMQ :5672
     │
  Eureka :8761 ← all services register
     │
     │  All 6 services also log to:
     ▼
  Logstash :5000 ──► Elasticsearch :9200 ──► Kibana :5601
```

| Component | Port | New? |
|-----------|------|------|
| Elasticsearch | 9200 | ✅ New |
| Logstash | 5000, 9600 | ✅ New |
| Kibana | 5601 | ✅ New |

---

### Kibana Setup (First Time)

After `docker-compose up --build`:

1. Open `http://localhost:5601`
2. Go to **Management → Stack Management → Index Patterns**
3. Click **Create index pattern**
4. Pattern: `lms-*` (matches all service indices)
5. Time field: `@timestamp`
6. Click **Create index pattern**
7. Go to **Discover** → select `lms-*` → see all logs

**Useful Kibana queries** (KQL syntax):
```
# All errors across all services
level: "ERROR"

# Logs from a specific service
service: "leave-service"

# Follow a single request across services
traceId: "abc123def456"

# Leave approval errors
service: "leave-service" AND level: "ERROR"

# All logs from last 15 minutes with full-text search
message: "circuit breaker" AND @timestamp > now-15m
```

---

### Log Correlation with Distributed Tracing

Since all services include `micrometer-tracing-bridge-brave`, every log line carries `traceId` and `spanId` in the MDC (Mapped Diagnostic Context). The logback configuration includes these in every JSON log event sent to Logstash.

**Example: tracing a leave approval across services**

```
Kibana query: traceId: "a1b2c3d4e5f67890"

Results:
@timestamp              service          level  message
2026-05-23 14:23:01.001  api-gateway      INFO   Routing POST /api/leaves/uuid/approve → leave-service
2026-05-23 14:23:01.045  leave-service    INFO   approveLeave() called for id=uuid, managerId=mgr-uuid
2026-05-23 14:23:01.089  leave-service    INFO   Feign call to employee-service for employee uuid
2026-05-23 14:23:01.134  employee-service INFO   GET /api/employees/uuid — returning employee profile
2026-05-23 14:23:01.178  leave-service    INFO   Manager verified, updating leave status to APPROVED
2026-05-23 14:23:01.201  leave-service    INFO   Publishing notification event for employee uuid
2026-05-23 14:23:01.234  notification-svc INFO   Received NotificationEvent type=LEAVE_APPROVED
```

One `traceId` query reconstructs the entire request journey across 4 services.

---

### Quick Revision — ELK Centralized Logging

| Concept | Detail |
|---------|--------|
| **Elasticsearch** | Stores logs as JSON documents; one index per service per day (`lms-{service}-YYYY.MM.dd`) |
| **Logstash** | TCP input on port 5000; `json_lines` codec; promotes app timestamp to `@timestamp` |
| **Kibana** | Access at `:5601`; create index pattern `lms-*`; use KQL to filter |
| **logstash-logback-encoder** | Maven dep that provides `LogstashTcpSocketAppender` + `LogstashEncoder` |
| **`<springProperty>`** | Reads from Spring's `Environment` (picks up `application.properties` + OS env vars) |
| **`AsyncAppender`** | Sends logs on background thread; `neverBlock=true` = drop instead of block |
| **`customFields`** | Adds `"service":"auth-service"` to every JSON log → used in Logstash index naming |
| **`LOGSTASH_HOST`** | Env var: `logstash` in Docker, `localhost` locally; service connects or silently fails |
| **`xpack.security.enabled=false`** | Dev only — disables ES 8.x auth requirement |
| **Named volume `elasticsearch-data`** | Logs survive `docker-compose down`; use `-v` flag to wipe |

**Log journey summary**: `Spring Boot → Logback AsyncAppender → LogstashTcpSocketAppender → Logstash TCP:5000 → Elasticsearch → Kibana`

**Correlation**: All logs carry `traceId` + `spanId` from `micrometer-tracing-bridge-brave` → search by `traceId` in Kibana to follow one request across all services.

---

---

<div style="page-break-before: always;"></div>

## 16. Interview Important Concepts

> This section covers the most frequently asked microservices interview questions with concise, structured answers.

---

### Q1. What are Microservices? How are they different from a Monolith?

**Answer:**
Microservices is an architectural style where an application is broken into small, independently deployable services, each responsible for one business capability and owning its own data. A monolith packages everything into a single deployable unit.

**Key differences:**
- **Deployment:** Monolith = deploy everything; Microservices = deploy each service independently
- **Scaling:** Monolith = scale the whole app; Microservices = scale only the bottleneck
- **Failure:** Monolith = one bug can crash all; Microservices = failures are isolated
- **Team:** Monolith = one team owns all; Microservices = small teams own each service
- **Database:** Monolith = shared database; Microservices = each service owns its DB (Database-per-service pattern)

---

### Q2. What is Service Discovery? Why is it needed?

**Answer:**
Service Discovery is the mechanism by which services automatically find each other's network address without hardcoding IPs. In Docker/cloud environments, containers get dynamic IPs that change on every restart — hardcoding is impossible.

**Eureka** is the service registry used here (Netflix OSS, integrated with Spring Cloud):
- Services **register** on startup with their IP, port, and health status
- Services send **heartbeats** every 30s; Eureka evicts instances that stop sending
- Callers **query** Eureka to get live instance addresses

**Two types:** Client-side (Spring Cloud — used here) and Server-side (AWS ALB, NGINX).

---

### Q3. What is an API Gateway and why do we use one?

**Answer:**
An API Gateway is a single entry point for all client requests. It acts as a reverse proxy that handles cross-cutting concerns centrally:
- **Authentication** — validates JWT once; downstream services don't need JWT libraries
- **Routing** — maps URL paths to backend services via Eureka
- **Header injection** — adds `X-User-Id`, `X-User-Role`, `X-User-Email` after token validation
- **Single exposure** — only the gateway port (8080) is exposed; all other service ports are internal

**In Spring Cloud:** `spring-cloud-starter-gateway` built on WebFlux (reactive). **Never add `spring-boot-starter-web`** — it conflicts.

---

### Q4. What is JWT? How does JWT-based authentication work?

**Answer:**
**JWT (JSON Web Token)** is a compact, stateless, self-contained token with three parts: **Header** (algorithm), **Payload** (claims: userId, role, email, expiry), and **Signature** (HMAC-SHA256 of header+payload using a shared secret).

**Flow in this system:**
1. Client logs in → Auth Service validates password with BCrypt → generates JWT signed with `HS256`
2. Client sends `Authorization: Bearer <token>` on subsequent requests
3. Gateway's `JwtAuthenticationFilter` validates the signature and expiry → injects user info as headers
4. Downstream services read `X-User-Id` / `X-User-Role` headers — no JWT parsing needed there

**Stateless** = server stores no sessions; any instance can validate any token as long as it has the secret.

---

### Q5. What is a Circuit Breaker? Explain its three states.

**Answer:**
A Circuit Breaker prevents cascade failures by stopping calls to a failing service after a failure threshold is reached.

**Three states:**
- **CLOSED** (normal) — all calls go through; failures are counted in a sliding window
- **OPEN** (failing fast) — circuit opens when failure rate ≥ threshold; all calls immediately go to fallback without hitting the real service; stays open for `wait-duration` (10s here)
- **HALF_OPEN** (probing) — after wait expires, lets N test calls through (`permitted-number-of-calls-in-half-open-state=3`); if tests pass → CLOSED; if any fail → OPEN again

**Why fail fast?** Under load, waiting for timeouts (3s each) blocks all threads. An open circuit fails in microseconds, freeing threads immediately.

**Implementation:** `@CircuitBreaker(name = "employee-service", fallbackMethod = "fallback")` — Spring AOP proxy intercepts calls and manages the state machine.

---

### Q6. What is the difference between `@CircuitBreaker`, `@Retry`, and `@Bulkhead`?

| Annotation | Purpose | When to use |
|-----------|---------|------------|
| **`@CircuitBreaker`** | Stop calling a failing service; fail fast | Synchronous inter-service calls (Feign) |
| **`@Retry`** | Automatically retry on transient failures | Flaky infrastructure (RabbitMQ publish) |
| **`@Bulkhead`** | Limit concurrent threads on a method | Protect thread pool under high read load |

**Key rule:** `@Retry` must be on a **separate Spring bean** — Spring AOP proxies don't intercept `this.method()` calls (self-invocation problem).

---

### Q7. What is RabbitMQ? What is the Exchange-Queue-Binding model?

**Answer:**
RabbitMQ is a message broker that implements AMQP. Producers send messages to an **Exchange**; the Exchange routes them to **Queues** based on **Bindings** (routing rules); Consumers read from Queues.

**Exchange types:**
- **Direct** (used here) — exact routing key match
- **Topic** — wildcard pattern matching (`*` = one word, `#` = many)
- **Fanout** — broadcasts to all bound queues, ignores routing key

**In this project:** One `lms.direct` DirectExchange with three routing keys:
- `user.registered` → Employee Service (create profile)
- `employee.created` → Leave Service (init balances)
- `notification.send` → Notification Service (log event)

**`durable=true`** on Exchange and Queue = they survive broker restarts.

---

### Q8. What is the self-invocation problem with Spring AOP?

**Answer:**
Spring AOP works through **proxies** — when you inject a bean and call its method, the call goes through the proxy, which applies the annotation's behavior (`@Retry`, `@CircuitBreaker`, etc.).

**Problem:** When a method calls **another method in the same class** (`this.method()`), it bypasses the proxy entirely. The annotation is silently ignored.

**Solution:** Extract the annotated method into a **separate Spring bean** (`@Component`). Inject that bean, so calls go through the proxy.

```java
// WRONG — @Retry ignored (self-invocation)
@Service
class EmployeeService {
    @Retry(name="...")
    private void publishEvent() { ... }
    
    public void createEmployee() {
        publishEvent();  // this.publishEvent() — proxy bypassed!
    }
}

// CORRECT — separate bean, proxy is called
@Component
class EmployeeEventPublisher {
    @Retry(name="...")
    public void publishEvent() { ... }  // called through proxy
}
```

---

### Q9. What is Optimistic Locking? How does `@Version` work?

**Answer:**
**Optimistic Locking** assumes conflicts are rare — it doesn't lock the database row. Instead, it tracks a `version` number and checks it on update.

**How `@Version` works:**
- JPA adds `WHERE version = <current>` to every UPDATE statement
- If two transactions read the same row (both see `version=5`) and both try to update, the first succeeds and sets `version=6`
- The second UPDATE finds `version=5` is no longer there → `OptimisticLockException`

**In this project:** `LeaveBalance` has `@Version` to prevent the "double-spend" problem where two concurrent leave applications both see sufficient balance and both get approved, overdrawing the account.

**Optimistic vs Pessimistic:**
- **Optimistic** — no row locks; conflicts detected at write time; preferred for read-heavy scenarios
- **Pessimistic** — database row lock held during transaction; no conflicts possible but lower throughput

---

### Q10. How does request tracing work across microservices?

**Answer:**
**Micrometer Tracing with Brave** (`micrometer-tracing-bridge-brave`) adds a `traceId` and `spanId` to every log line via the MDC (Mapped Diagnostic Context).

- When a request enters the Gateway, a `traceId` is generated
- This `traceId` is propagated to all downstream services via HTTP headers (`X-B3-TraceId`)
- Each service's log entries include the same `traceId`
- In Kibana, filtering by `traceId: "abc123"` shows the complete journey of one request across Gateway → Leave Service → Employee Service → Notification Service

---

### Q11. What are the communication patterns in this system?

| Pattern | Services | Technology | When used |
|---------|---------|-----------|----------|
| **Synchronous REST** | Leave → Employee | OpenFeign | Need data back immediately (manager verification) |
| **Async event** | Auth → Employee | RabbitMQ | Fire-and-forget (create profile after signup) |
| **Async event** | Employee → Leave | RabbitMQ | Fire-and-forget (init leave balances) |
| **Async event** | Leave → Notification | RabbitMQ | Fire-and-forget (notify user of status change) |

**Rule of thumb:** Use **synchronous (Feign)** when you need a response to complete the operation. Use **asynchronous (RabbitMQ)** for notifications, events, and side effects that don't block the main flow.

---

### Q12. What is the Database-per-Service pattern?

**Answer:**
Each microservice has its own private database. No other service can directly query or write to another service's database — all data access goes through the owning service's API.

**Benefits:** Services are loosely coupled; each can choose its own database type; schema changes in one service don't break others.

**Challenge:** Cross-service queries require API calls or event-driven data replication. In this project, the Leave Service doesn't query the Employee database directly — it calls the Employee Service via Feign.

**In this project:** Each service uses its own in-memory H2 database (`authdb`, `employeedb`, `leavedb`, `notificationdb`).

---

### Q13. Why does the Gateway use Spring WebFlux instead of Spring MVC?

**Answer:**
Spring Cloud Gateway is built on **Spring WebFlux**, which is **non-blocking and reactive**. This means a single thread can handle thousands of concurrent connections by not blocking while waiting for I/O (database queries, HTTP calls to services).

Spring MVC is **blocking** — each request holds a thread from start to finish. Under high load with many concurrent connections, the thread pool would be exhausted.

**Critical rule:** Never add `spring-boot-starter-web` to the gateway's `pom.xml` — it pulls in Spring MVC which conflicts with WebFlux and causes startup failure.

**Gateway-specific types:**
- `ServerWebExchange` — reactive equivalent of `HttpServletRequest` + `HttpServletResponse`
- `Mono<Void>` — reactive return type representing an async completion signal
- `request.mutate()` — creates immutable copy with modified headers (WebFlux requests are immutable)

---

<div style="page-break-before: always;"></div>

## 17. Final Quick Revision Cheat Sheet

> One-stop reference for last-minute interview preparation.

---

### Annotations Quick Reference

| Annotation | Service | What it does |
|-----------|---------|-------------|
| `@EnableEurekaServer` | Eureka main class | Activates the service registry |
| `@EnableDiscoveryClient` | All other main classes | Registers with Eureka on startup |
| `@EnableFeignClients` | Leave main class | Activates Feign proxy generation — **required** |
| `@EnableWebSecurity` | Auth security config | Activates Spring Security |
| `@FeignClient(name=..., fallback=...)` | Leave EmployeeClient | Declares a declarative REST client |
| `@RabbitListener(queues=...)` | All consumers | Subscribes to a RabbitMQ queue |
| `@CircuitBreaker(name=..., fallbackMethod=...)` | Leave service | Wraps method with circuit breaker |
| `@Bulkhead(type=SEMAPHORE)` | Employee/Leave service | Limits concurrent thread access |
| `@Retry(name=..., fallbackMethod=...)` | EmployeeEventPublisher | Auto-retries on exception |
| `@Transactional` | Leave service | Atomic DB operations |
| `@Version` | LeaveBalance entity | Optimistic locking — prevents double-spend |
| `@PrePersist` | Leave, Notification entities | Auto-sets timestamp on INSERT |
| `@Enumerated(EnumType.STRING)` | User, Employee, Leave entities | Store enum as string, not integer |
| `@GeneratedValue(strategy=UUID)` | Auto-UUID entities | Auto-generate UUID primary key |
| `@RestControllerAdvice` | All services | Global exception handler |
| `CommandLineRunner` | DataSeeders | Runs after Spring context loads — seeds data |

---

### Configuration Properties Quick Reference

| Property | Service | Purpose |
|---------|---------|---------|
| `eureka.client.register-with-eureka=false` | Eureka server | Server doesn't register with itself |
| `eureka.client.fetch-registry=false` | Eureka server | Server doesn't fetch its own registry |
| `eureka.server.enable-self-preservation=false` | Eureka server | Evict stale instances immediately (dev) |
| `eureka.instance.prefer-ip-address=true` | All clients | Register by IP (needed in Docker) |
| `spring.cloud.gateway.routes[n].uri=lb://service-name` | Gateway | Load-balanced Eureka routing |
| `spring.cloud.openfeign.circuitbreaker.enabled=true` | Leave service | Wire Feign with Resilience4j CB |
| `resilience4j.circuitbreaker.instances.X.sliding-window-size=5` | Leave service | Evaluate failure rate over last 5 calls |
| `resilience4j.circuitbreaker.instances.X.failure-rate-threshold=50` | Leave service | Open circuit if 50% fail |
| `resilience4j.circuitbreaker.instances.X.wait-duration-in-open-state=10s` | Leave service | Stay OPEN for 10s before HALF_OPEN |
| `spring.rabbitmq.listener.simple.retry.enabled=true` | Leave, Notification | Retry failed listener up to max-attempts |
| `spring.jpa.hibernate.ddl-auto=create-drop` | All services | Recreate schema on startup (dev only) |
| `jwt.secret=${JWT_SECRET:default}` | Auth + Gateway | Shared secret for signing/verifying JWT |
| `logstash.host=${LOGSTASH_HOST:localhost}` | All services | ELK log destination |
| `spring.h2.console.settings.web-allow-others=true` | All services | Allow H2 console access from Docker host |

---

### Communication Flow Summary

```
1. POST /api/auth/login
   → Auth validates BCrypt password → issues JWT → client stores token

2. Any authenticated request (e.g., POST /api/leaves)
   → Gateway validates JWT → injects X-User-Id, X-User-Role, X-User-Email
   → Routes to Leave Service

3. Leave Service applies leave
   → Validates 5 rules (past date, overlap, balance, etc.)
   → Saves LeaveApplication (status=PENDING)
   → pendingDays += N (optimistic lock on LeaveBalance)
   → Publishes NotificationEvent → RabbitMQ → Notification Service logs it

4. Manager approves (PUT /api/leaves/{id}/approve)
   → @CircuitBreaker wraps the method
   → Feign calls Employee Service to verify manager relationship
   → Updates status=APPROVED, usedDays += N, pendingDays -= N
   → Publishes NotificationEvent → RabbitMQ → Notification Service logs it

5. Auth signs up a new user
   → Publishes UserRegisteredEvent → Employee Service creates profile
   → Employee Service publishes EmployeeCreatedEvent → Leave Service initializes balances
```

---

### The 5 Leave Validation Rules (memorize these)

1. **Past date** — `startDate` cannot be before today
2. **End before start** — `endDate` must be on or after `startDate`
3. **Zero working days** — must include at least one weekday
4. **Insufficient balance** — `availableDays` (= `totalDays - usedDays - pendingDays`) must cover requested days
5. **Overlap** — no existing `PENDING` or `APPROVED` leave for the same employee in the same date range

---

### Leave Balance Initial Values

| Leave Type | Total Days |
|-----------|-----------|
| **CASUAL** | 12 days |
| **SICK** | 10 days |
| **PRIVILEGE** | 15 days |

`availableDays = totalDays - usedDays - pendingDays` (computed, not stored in DB)

---

### Port Reference

| Service | Port | Key Role |
|---------|------|---------|
| API Gateway | **8080** | Single entry point — only publicly exposed port |
| Auth Service | 8081 | JWT generation, BCrypt, UserRegistered events |
| Employee Service | 8082 | Profile CRUD, EmployeeCreated events |
| Leave Service | 8083 | Business logic, Feign → Employee, Circuit Breaker |
| Notification Service | 8084 | Pure consumer — log only |
| Eureka | 8761 | Service registry dashboard |
| RabbitMQ AMQP | 5672 | Message broker protocol port |
| RabbitMQ Management | 15672 | Browser UI (guest/guest) |
| Elasticsearch | 9200 | Log storage + search REST API |
| Logstash TCP | 5000 | Receives JSON log events from services |
| Kibana | 5601 | Log visualization UI |

---

### Most Common Interview Mistakes to Avoid

| Wrong statement | Correct statement |
|----------------|-------------------|
| "API Gateway stores the JWT" | Gateway **validates** the JWT; it does not store it |
| "Services share a database" | Each service owns its **own private database** |
| "Feign calls go through the Gateway" | Feign calls go **directly** between services via Eureka — gateway is bypassed |
| "`@Retry` is on the same class method" | `@Retry` needs a **separate Spring bean** to avoid self-invocation proxy bypass |
| "Circuit breaker opens on business exceptions" | Business exceptions in `ignore-exceptions` are **not counted** as failures |
| "RabbitMQ `durable` = messages survive restart" | `durable` = **Exchange/Queue structure** survives restart; for messages you also need persistent delivery mode |
| "WebFlux and Spring MVC can coexist in Gateway" | They **conflict** — never add `spring-boot-starter-web` to the gateway |
| "`@EnableFeignClients` is optional" | It is **mandatory** — without it, `@FeignClient` interfaces are never proxied |

---

*End of MICROSERVICES SPRING BOOT Notes*
*System: Leave Management System | Stack: Spring Boot 3.2.5 · Spring Cloud 2023.0.1 · Java 17 · ELK 8.12.0*
