# Nexo Authentication API

Production-ready authentication and authorization REST API built with Java 21, Spring Boot 3.5 and Spring Security 6.

## Features

- **RS256 JWTs + JSON Web Key Set** — tokens are signed with an asymmetric RSA key; consumers validate them against the public **`/.well-known/json-web-key-set.json`** endpoint. No shared secrets between services, keys can rotate via `kid`.
- **Machine-to-machine auth** — OAuth2 **client_credentials** grant (`POST /api/v1/authentication/token`, RFC 6749 form-encoded) backed by a service-client registry with scoped permissions, hashed secrets shown once, and secret rotation.
- **Refresh token rotation with reuse detection** — presenting a rotated token revokes the whole session family.
- **Google OAuth2** — API login with ID-token verification against Google JSON Web Key Set, browser `oauth2Login` flow with one-time code exchange, automatic registration, account linking/unlinking. ID tokens are never stored.
- **RBAC** — 2 seeded roles (`ADMIN`, `USER`), granular permissions, per-user direct grants, role hierarchy, `@PreAuthorize` on every admin endpoint.
- **Versioned API** — every business endpoint lives under `/api/v1/`, so contracts can evolve without breaking consumers.
- **Idempotency** — send an `Idempotency-Key` header on any `/v1` POST and retries replay the original response instead of duplicating resources (Redis-backed, 24h window, 409 on concurrent duplicates).
- **Resilience** — Resilience4j retry + circuit breaker (with slow-call detection and explicit timeouts) on Google JSON Web Key Set verification (breaker-open maps to 503).
- **Reliable messaging** — two transactional outboxes relayed to Kafka (at-least-once, ordered per user): user lifecycle events and notification commands. This service never sends email itself; it publishes commands that the notification service routes and renders. Scheduled jobs are guarded by ShedLock so they run on exactly one instance when scaled out.
- **Brute-force protection** — per-account lockout, per-IP failure budget (credential stuffing), timing-attack equalization (dummy BCrypt on unknown users), Redis rate limiting (strict budget on `/api/v1/authentication/**`).
- **Account lifecycle** — email verification, password reset/change, email change with confirmation, remember-me, soft delete, avatar upload.
- **Sessions** — device session list, revoke one / revoke all, logout / logout-all, Redis access-token blacklist.
- **Auditing** — append-only audit log (own transaction, survives rollbacks), login attempt trail, `created_by/updated_by/@Version` on entities.
- **Observability** — correlation IDs (`X-Request-Id`), OpenTelemetry distributed tracing (OTLP, opt-in), trace/span ids in logs, structured JSON logs (prod), liveness/readiness health groups (readiness gates on DB + Redis), Prometheus metrics, build/git info on `/actuator/info`.
- **Supply chain** — CycloneDX SBOM generated on every build; GitHub Actions CI runs tests + coverage gate, Trivy dependency scan and Trivy image scan.
- **API contract** — uniform `{success,data,message,timestamp,requestId}` envelope, standardized errors, full OpenAPI/Swagger.

## Quick start

```bash
cp .env.example .env          # fill in JWT_PRIVATE_KEY and Google credentials
docker compose up --build
```

| Service    | URL                                    |
|------------|----------------------------------------|
| API        | http://localhost:8080                   |
| Swagger UI | http://localhost:8080/swagger-ui.html   |

Local dev without Docker for the app itself:

```bash
docker compose up postgres redis -d
./mvnw spring-boot:run          # dev profile is the default
```

## Tests

```bash
./mvnw test        # unit tests
./mvnw verify      # + integration tests (Testcontainers, requires Docker) + JaCoCo gate (72% bundle, 50% per security-critical class)
```

## Project structure

Organized in four layers: **api** (HTTP boundary), **application** (use cases /
business orchestration), **domain** (entities, DTOs, business rules) and
**infrastructure** (persistence, external systems).

```
src/main/java/com/nexo/authentication/
├── AuthenticationApplication.java
│
├── api/                     # Everything that faces the outside world (HTTP)
│   ├── config/              # SecurityConfig, WebConfig, OpenApiConfig
│   ├── controller/          # Auth, Users, Roles, Permissions, Sessions, AuditLogs
│   ├── exception/           # GlobalExceptionHandler (@RestControllerAdvice)
│   ├── filter/              # CorrelationIdFilter
│   ├── security/            # JWT filter, entry point, access-denied handler
│   │   ├── oauth2/          # OAuth2 login success/failure handlers, user service
│   │   └── ratelimit/       # RateLimitFilter
│   └── util/                # HttpRequestUtils
│
├── application/             # Business logic / use cases
│   ├── mapper/               # MapStruct mappers (entity <-> DTO)
│   ├── security/             # JwtService, CustomUserDetails(Service), SecurityUtils
│   └── service/              # Auth, Token, Password, EmailVerification, Google,
│                              # User, Role, Permission, Session, Audit, LoginAttempt...
│
├── domain/                  # Core model — no framework/infra dependencies
│   ├── config/               # AppProperties (typed configuration)
│   ├── dto/
│   │   ├── request/           # Validated request records
│   │   └── response/          # ApiResponse envelope, ErrorResponse, PageResponse...
│   ├── entity/                # User, Role, Permission, RefreshToken, UserSession...
│   │   └── enums/
│   ├── exception/             # ApiException hierarchy (business errors)
│   ├── util/                  # TokenHasher, AuditActions
│   └── validation/            # @StrongPassword
│
└── infrastructure/           # Persistence and external system adapters
    ├── config/                # JpaAuditingConfig, AsyncConfig, KafkaConfiguration (owns the user-events topic)
    ├── messaging/             # User lifecycle events + notification commands: payloads and outbox relays
    ├── repository/            # Spring Data JPA repositories + specifications
    ├── security/
    │   ├── oauth2/             # GoogleTokenVerifier, GoogleUserInfo (Google JSON Web Key Set)
    │   └── ratelimit/         # RedisRateLimiter
    └── service/                # EmailService (enqueues notification commands),
                                 # TokenBlacklistService, OneTimeCodeService (Redis)

src/main/resources/
├── application.yml / application-dev.yml / application-prod.yml
├── logback-spring.xml
└── db/migration/    # Flyway: one file per feature (users, roles and permissions, sessions...); db/seed-dev has dev-only data
```

## Key endpoints

| Area | Endpoints |
|------|-----------|
| Discovery | `GET /.well-known/json-web-key-set.json` — public keys for token validation (no auth) |
| Auth | `POST /api/v1/authentication/register`, `/api/v1/authentication/login`, `/api/v1/authentication/google`, `/api/v1/authentication/token` (client_credentials), `/api/v1/authentication/refresh`, `/api/v1/authentication/logout`, `/api/v1/authentication/logout-all`, `/api/v1/authentication/forgot-password`, `/api/v1/authentication/reset-password`, `/api/v1/authentication/change-password`, `/api/v1/authentication/verify-email`, `/api/v1/authentication/resend-verification`, `/api/v1/authentication/change-email`, `/api/v1/authentication/confirm-email-change`, `/api/v1/authentication/oauth2/exchange`, `/api/v1/authentication/google/link`, `DELETE /api/v1/authentication/google/unlink`, `GET /api/v1/authentication/me`, `DELETE /api/v1/authentication/account` |
| Users | `GET/POST /api/v1/users`, `GET/PUT/PATCH/DELETE /api/v1/users/{id}`, `PATCH /api/v1/users/{id}/roles|permissions|status|photo` |
| Roles | `GET/POST /api/v1/roles`, `GET/PUT/DELETE /api/v1/roles/{id}` |
| Permissions | `GET/POST /api/v1/permissions`, `GET/PUT/DELETE /api/v1/permissions/{id}` |
| Service clients | `GET/POST /api/v1/service-clients`, `GET/PUT/DELETE /api/v1/service-clients/{id}`, `POST /api/v1/service-clients/{id}/rotate-secret` |
| Sessions | `GET /api/v1/sessions`, `DELETE /api/v1/sessions/{id}`, `DELETE /api/v1/sessions` |
| Audit | `GET /api/v1/audit-logs` (filters: userId, action, status, from, to + pagination/sorting) |

### Consuming tokens from another service

1. Register a service client (`POST /api/v1/service-clients`, requires `SERVICE_CLIENT_MANAGE`) and store the returned secret.
2. Request a token: `POST /api/v1/authentication/token` with `grant_type=client_credentials&client_id=...&client_secret=...` (form-encoded).
3. Validate any token (user or service) by fetching `GET /.well-known/json-web-key-set.json` and verifying the RS256 signature — no shared secret needed. Spring consumers just set `spring.security.oauth2.resourceserver.jwt.jwk-set-uri`.

## Talking to the notification service

This service sends no email of its own: every message is a **notification
command** published to `nexo.notifications.commands`, and the notification
service owns routing, preferences, templates and delivery. Two topics carry the
whole integration, both written through a transactional outbox so nothing is
lost when Kafka is down:

| Topic | Owner | Payload |
|-------|-------|---------|
| `nexo.notifications.commands` | notification | `NotificationCommandPayload` — `schemaVersion` (1), `messageId` (idempotency), `source`, `occurredAt`, `category` (`AUTHENTICATION_SECURITY`), `recipient` (`userId`, `email`, `displayName`, `locale`), `email` (`template`, `variables`) |
| `nexo.authentication.user-events` | authentication | `UserLifecycleEvent` — `eventType` (USER_CREATED / USER_SYNC / USER_UPDATED / USER_EMAIL_CHANGED / USER_DELETED), `userId`, `email`, `firstName`, `lastName`, `locale`, `occurredAt` |

Both records mirror the ones the notification service deserializes, field for
field; changing one without the other breaks the contract. Templates
(`security.email-verification`, `security.password-reset`,
`security.email-change-confirmation`, `security.password-changed`) and the
category code must exist in the notification catalogue — unknown values are
rejected into its dead letter topic instead of being delivered. Only the token
travels in `variables`: the frontend links are built on the notification side.

Messages are keyed by user id so one recipient keeps its ordering, and the
`X-Request-Id` of the originating HTTP request rides along as a Kafka header,
so a single correlation id spans authentication → Kafka → notification →
the delivered email.

## Configuration

All secrets come from environment variables — see `.env.example`. Without a profile (or with `prod`) the defaults are the production ones and the application **fails fast** when a secret is missing: `JWT_PRIVATE_KEY`, `MONITORING_PASSWORD` and the three service-client secrets. Only the `dev` profile adds local conveniences (ephemeral signing key, demo data, seeded admin, Swagger, no rate limit, known dev secrets).

| Variable | Purpose |
|----------|---------|
| `JWT_PRIVATE_KEY` | RSA PKCS#8 key (at least 2048 bits) for RS256 signing (PEM / base64 PEM / base64 DER). Generate: `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 \| base64 -w0` |
| `JWT_PREVIOUS_PUBLIC_KEYS` | Comma-separated public keys of previous signing keys, still accepted and published in the JWKS during a rotation |
| `COLLECTOR_SERVICE_CLIENT_SECRET`, `CONTENT_SERVICE_CLIENT_SECRET`, `DELIVERY_SERVICE_CLIENT_SECRET` | Secrets of the machine clients of the other services; synced into the database on every start (a changed value rotates the secret) |
| `TRUSTED_PROXIES` | Regex of the reverse proxies allowed to set `X-Forwarded-For` (default: loopback only). Anything else's header is ignored |
| `REVOCATION_FAIL_CLOSED` | `true` (default): when Redis is down, authenticated calls get 503 instead of skipping the revocation checks |
| `MONITORING_USERNAME`, `MONITORING_PASSWORD` | HTTP Basic credentials for `/actuator/prometheus`, `/actuator/metrics` and `/actuator/info` |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Redis (rate limit, blacklist, OAuth2 codes, idempotency) |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Google OAuth2 |
| `ADMIN_SEED_ENABLED`, `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Creates the first administrator when it does not exist (off by default; requires a strong `ADMIN_PASSWORD`) |
| `FRONTEND_BASE_URL`, `CORS_ALLOWED_ORIGINS` | Frontend integration |
| `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_SECURITY_PROTOCOL` | Kafka broker (`localhost:29092` from the host, `nexo-kafka:9092` inside the `nexo` network) |
| `USER_EVENTS_ENABLED`, `USER_EVENTS_TOPIC`, `USER_EVENTS_PARTITIONS`, `KAFKA_TOPIC_REPLICAS` | Kafka user lifecycle events (transactional outbox); this service owns and creates the topic |
| `NOTIFICATIONS_ENABLED`, `NOTIFICATION_COMMANDS_TOPIC` | Notification commands published to the notification service (transactional outbox) |
| `TRACING_ENABLED`, `OTLP_ENDPOINT`, `TRACING_SAMPLING_PROBABILITY` | OpenTelemetry tracing export |

## Production deployment

- **TLS and client IPs** — terminate TLS at a reverse proxy that sets `X-Forwarded-For`/`X-Forwarded-Proto` and list it in `TRUSTED_PROXIES`; the app resolves the client IP through Tomcat's `RemoteIpValve` and ignores the header from anyone else. Rate limiting, the per-IP failure budget and the audit trail key off that resolved address.
- **Fail-fast configuration** — without the `dev` profile the service refuses to start without `JWT_PRIVATE_KEY`, `MONITORING_PASSWORD`, the service-client secrets and (in `prod`) the database credentials.
- **First administrator** — start once with `ADMIN_SEED_ENABLED=true` and a strong `ADMIN_PASSWORD`, then turn the seed off.
- **Key rotation** — put the new key in `JWT_PRIVATE_KEY` and the old public key in `JWT_PREVIOUS_PUBLIC_KEYS`; remove the old one once its tokens have expired (access tokens last 15 minutes).
- **Revocation** — logging out, revoking a session, resetting a password, disabling or deleting an account and changing roles invalidate the affected access tokens here immediately. The other services validate tokens on their own through the JWKS, so there a revoked access token keeps working until it expires (15 minutes).
- **State** — the service itself is stateless (JWT + Redis + Postgres); scale horizontally at will. Scheduled jobs coordinate through ShedLock.
- **Data layer** — Postgres and Redis are single points of failure unless deployed managed/replicated with tested backups. During a Redis outage rate limiting fails open, while revocation checks fail closed (authenticated calls answer 503) unless `REVOCATION_FAIL_CLOSED=false`.
- **Load testing** — a k6 baseline for `/login` and `/refresh` lives in `load/login-refresh.js`: `k6 run -e BASE_URL=http://localhost:8080 load/login-refresh.js`.

## CI

`.github/workflows/authentication-ci.yml` (repo root) runs on every push/PR touching this service: full `mvn verify` (unit + Testcontainers integration tests + JaCoCo gate (72% bundle, 50% per security-critical class)), SBOM artifact upload, Trivy filesystem scan, Docker image build and Trivy image scan (fails on HIGH/CRITICAL fixable vulnerabilities).
