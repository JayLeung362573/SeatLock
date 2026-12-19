# SeatLock Architecture

## Request flow
Client → Controller (HTTP, validation) → Service (rules, @Transactional, locking)
→ Repository (Spring Data JPA) → PostgreSQL (schema via Flyway)

HoldExpiryJob (planned) → HoldService → Repository → PostgreSQL

## Files (current)
| File | Purpose |
|---|---|
| pom.xml | Maven build: Java 21, Spring Boot starters, dependencies |
| mvnw, mvnw.cmd, .mvn/ | Maven wrapper; builds without installing Maven |
| docker-compose.yml | Local PostgreSQL 17 on 127.0.0.1:5435 |
| src/main/java/com/seatlock/SeatlockApplication.java | Entry point; starts Spring and auto-configuration |
| src/main/resources/application.yml | Config; DB settings from env vars with local defaults |
| src/test/java/com/seatlock/TestcontainersConfiguration.java | Starts a throwaway PostgreSQL container for tests |
| src/test/java/com/seatlock/TestSeatlockApplication.java | Optional: runs the app locally with a Testcontainers PostgreSQL instead of docker-compose |
| src/test/java/com/seatlock/SeatlockApplicationTests.java | Checks the app context starts against real PostgreSQL |
| docs/ARCHITECTURE.md | This file |

## Planned
controller/, service/, repository/, entity/, dto/, exception/, job/,
db/migration/V1__init.sql, Dockerfile, .github/workflows/ci.yml
