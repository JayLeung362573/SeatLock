# SeatLock Architecture

## Request flow
Client → Controller (HTTP, validation) → Service (rules, @Transactional, locking)
→ Repository (Spring Data JPA) → PostgreSQL (schema via Flyway)

HoldExpiryJob (planned) → HoldService → Repository → PostgreSQL

## Data model
- events 1 ── * seats 1 ── * holds
- seats.version: optimistic-lock counter (@Version)
- holds.idempotency_key: UNIQUE, so the same request can't create two holds
- uq_holds_one_live_per_seat: at most one ACTIVE/CONFIRMED hold per seat (DB safety net)

## Files (current)
| File | Purpose |
|---|---|
| pom.xml | Maven build: Java 21, Spring Boot 4.2 starters, dependencies |
| mvnw, mvnw.cmd, .mvn/ | Maven wrapper; builds without installing Maven |
| docker-compose.yml | Local PostgreSQL 17 on 127.0.0.1:5435 (5433/5434 used by other projects) |
| src/main/java/com/seatlock/SeatlockApplication.java | Entry point; starts Spring and auto-configuration |
| src/main/java/com/seatlock/entity/Event.java | JPA entity for events (name, start time) |
| src/main/java/com/seatlock/entity/Seat.java | JPA entity for seats; guarded status changes; @Version for optimistic locking |
| src/main/java/com/seatlock/entity/SeatStatus.java | Enum: AVAILABLE, HELD, BOOKED |
| src/main/java/com/seatlock/entity/Hold.java | JPA entity for a 10-min seat claim; guarded transitions; idempotency key |
| src/main/java/com/seatlock/entity/HoldStatus.java | Enum: ACTIVE, CONFIRMED, EXPIRED, RELEASED |
| src/main/resources/application.yml | Config; DB settings from env vars with local defaults |
| src/main/resources/db/migration/V1__init.sql | Flyway migration: tables, constraints, partial indexes |
| src/test/java/com/seatlock/TestcontainersConfiguration.java | Starts a throwaway PostgreSQL 17 container for tests |
| src/test/java/com/seatlock/TestSeatlockApplication.java | Optional: runs the app locally with a Testcontainers PostgreSQL |
| src/test/java/com/seatlock/SeatlockApplicationTests.java | Checks the app starts: Flyway runs, Hibernate validates the schema |
| docs/ARCHITECTURE.md | This file |

## Planned
controller/, service/, repository/, dto/, exception/, job/, Dockerfile, .github/workflows/ci.yml