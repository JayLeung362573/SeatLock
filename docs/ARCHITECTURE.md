# SeatLock Architecture

## Request flow
Client → Controller (HTTP, validation) → Service (rules, @Transactional, locking)
→ Repository (Spring Data JPA) → PostgreSQL (schema via Flyway)

HoldExpiryJob (every 30 s)

## Data model
- events 1 ── * seats 1 ── * holds
- seats.version: optimistic-lock counter (@Version)
- holds.idempotency_key: UNIQUE, so the same request can't create two holds
- uq_holds_one_live_per_seat: at most one ACTIVE/CONFIRMED hold per seat (DB safety net)

## Concurrency
Two requests can both read a seat as AVAILABLE. HoldService flushes the seat UPDATE
("... WHERE id=? AND version=?") right away; PostgreSQL row-locks it, so the second request
waits, then matches 0 rows → ObjectOptimisticLockingFailureException → 409.
The partial unique index (one live hold per seat) is a second, database-level guarantee.
Idempotency race: two requests with the same key can both miss the lookup. If the attempt fails
(seat already HELD, optimistic lock, or unique-key violation), createHold looks the key up again after rollback:
same request → return the winner's hold; different request → 409; key not found → normal seat conflict 409.
Confirm vs expiry: both load hold + seat in one query and both update the seat, so @Version
lets only one commit. The loser's transaction rolls back completely.

## Files (current)
| File | Purpose |
|---|---|
| pom.xml | Maven build: Java 21, Spring Boot 4.2 starters, dependencies |
| mvnw, mvnw.cmd, .mvn/ | Maven wrapper; builds without installing Maven |
| docker-compose.yml | Local stack: PostgreSQL 17 (127.0.0.1:5435, healthcheck) + app (8080, connects to db:5432) |
| Dockerfile | Multi-stage build: JDK stage builds the jar, JRE stage runs it as non-root |
| .dockerignore | Keeps target/, .git, logs out of the image build |
| src/main/java/com/seatlock/SeatlockApplication.java | Entry point; starts Spring and auto-configuration |
| src/test/java/com/seatlock/MutableClock.java | Fake clock that tests can move forward |
| src/test/java/com/seatlock/HoldExpiryJobTest.java | Expiry rules, plus confirm vs expiry race (x10) |
| src/main/java/com/seatlock/config/SchedulingConfig.java | Enables @Scheduled jobs |
| src/main/java/com/seatlock/job/HoldExpiryJob.java | Every 30 s: expires up to 100 due holds, one transaction each |
| src/main/java/com/seatlock/entity/Event.java | JPA entity for events (name, start time) |
| src/main/java/com/seatlock/entity/Seat.java | JPA entity for seats; guarded status changes; @Version for optimistic locking |
| src/main/java/com/seatlock/entity/SeatStatus.java | Enum: AVAILABLE, HELD, BOOKED |
| src/main/java/com/seatlock/entity/Hold.java | JPA entity for a 10-min seat claim; guarded transitions; idempotency key |
| src/main/java/com/seatlock/entity/HoldStatus.java | Enum: ACTIVE, CONFIRMED, EXPIRED, RELEASED |
| src/main/java/com/seatlock/controller/EventController.java | HTTP endpoints: create event, list seats; no business logic |
| src/main/java/com/seatlock/service/EventService.java | Creates event + N seats in one @Transactional; 404 for unknown event |
| src/main/java/com/seatlock/repository/EventRepository.java | Spring Data repository for events (CRUD generated) |
| src/main/java/com/seatlock/repository/SeatRepository.java | Seat queries; derived query findByEventIdOrderBySeatNumberAsc |
| src/main/java/com/seatlock/repository/HoldRepository.java | Hold queries: by idempotency key, hold + seat in one query, due holds |
| src/main/java/com/seatlock/dto/CreateEventRequest.java | Request body + validation rules (name, future start, 1–500 seats) |
| src/main/java/com/seatlock/dto/EventResponse.java | Event JSON returned by the API |
| src/main/java/com/seatlock/dto/SeatResponse.java | Seat JSON returned by the API; maps from entity |
| src/main/java/com/seatlock/exception/NotFoundException.java | Thrown for missing resources → 404 |
| src/main/resources/application.yml | Config; DB settings from env vars with local defaults |
| src/main/resources/db/migration/V1__init.sql | Flyway migration: tables, constraints, partial indexes |
| src/test/java/com/seatlock/TestcontainersConfiguration.java | Starts a throwaway PostgreSQL 17 container for tests |
| src/test/java/com/seatlock/TestSeatlockApplication.java | Optional: runs the app locally with a Testcontainers PostgreSQL |
| src/test/java/com/seatlock/SeatlockApplicationTests.java | Checks the app starts: Flyway runs, Hibernate validates the schema |
| src/test/java/com/seatlock/EventControllerTest.java | HTTP tests: create + list seats, 404, 400 validation |
| src/test/java/com/seatlock/HoldControllerTest.java | HTTP tests: hold, 409s, idempotent replay, confirm, ownership |
| src/main/java/com/seatlock/config/ClockConfig.java | Clock bean; services get "now" from it so tests can control time |
| src/main/java/com/seatlock/controller/HoldController.java | HTTP: create hold (requires Idempotency-Key header), confirm hold |
| src/main/java/com/seatlock/dto/CreateHoldRequest.java | Hold request body: seatId, customerId (validated) |
| src/main/java/com/seatlock/dto/ConfirmHoldRequest.java | Confirm request body: customerId |
| src/main/java/com/seatlock/dto/HoldResponse.java | Hold JSON returned by the API |
| src/main/java/com/seatlock/exception/ConflictException.java | Thrown on state conflicts → 409 |
| src/main/java/com/seatlock/exception/GlobalExceptionHandler.java | Maps exceptions to JSON errors: 400, 404, 409 |
| src/test/java/com/seatlock/ConcurrentHoldTest.java | 50 real HTTP requests per race (x5 each): one seat/many keys → 1 winner; same key retried → same hold; same key/different seats → 1 hold |
| .github/workflows/ci.yml | CI: runs all tests, builds the Docker image, and publishes it to ghcr.io from main |
| src/main/java/com/seatlock/service/HoldService.java | Hold, confirm and expire rules; re-checks the Idempotency-Key after any conflict |
| docs/ARCHITECTURE.md | This file |

## Deployment
- EC2 (Amazon Linux 2023) runs the image from ghcr.io in Docker, port 80 → 8080
- RDS PostgreSQL 17: no public access; port 5432 is open only to the app's security group
- Database settings come from an env file on the server and are never stored in Git