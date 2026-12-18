# Peer Tutoring Exchange

Spring Boot 4.1.4 / Java 21 REST API for **Peer Tutoring Exchange**, focused on the complete end-to-end **SessionRequest** workflow with JWT authentication, ownership checks, transactional slot locking, and integration tests.

## Architecture & Scope

- **Fully implemented controller**: `SessionRequestController` (`/api/session-requests`)
- **Minimal supporting auth**: `AuthController` (`/api/auth/register`, `/api/auth/login`) for obtaining JWT tokens
- **Domain entities & repositories**: `Account`, `TutorProfile`, `Subject`, `TimeSlot`, `SessionRequest`, `Notification`
- **Concurrency & integrity safeguards**:
  - `PESSIMISTIC_WRITE` lock on `TimeSlot` (and learner `Account` in consistent lock order) inside `@Transactional` `acceptRequest` and `cancelRequest`
  - `@Version` optimistic locking on `TimeSlot`
  - Database unique constraint on `session_requests.confirmed_slot_id` (populated only while `CONFIRMED`/`COMPLETED`, `NULL` otherwise)
  - Prevents double-booking a slot (`409 Conflict`) and prevents a learner from having overlapping `CONFIRMED` sessions (`409 Conflict`)
  - In-app `Notification` created in the same transaction on `accept` and `decline`

## Prerequisites

- Java 21+
- Maven (or use the included `./mvnw` / `mvnw.cmd` wrapper)

## Run & Test

```bash
# Run tests (H2 in-memory database)
./mvnw test

# Run the application (starts on http://localhost:8080)
./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

### Docker

```bash
docker build -t peer-tutoring-exchange .
docker run -p 8080:8080 peer-tutoring-exchange
```

### Switching to PostgreSQL & Production Secrets

`src/main/resources/application.properties` uses H2 by default (with H2 console enabled at `/h2-console`). To switch to PostgreSQL, comment out the H2 settings and uncomment the PostgreSQL section in `src/main/resources/application.properties`.

For JWT configuration, `app.jwt.secret` defaults to a dev-only Base64 key and can be overridden via environment variables:
- `JWT_SECRET`: Base64-encoded secret key (at least 256 bits / 32 bytes)
- `JWT_EXPIRATION_MS`: token TTL in milliseconds (defaults to `86400000`)

## Sample Seed Data (`DataSeeder`)

All seeded accounts use password: `Password123!`

| Email | Role | Notes |
| --- | --- | --- |
| `tutor.java@example.com` | `TUTOR` | Teaches `Java`, `Spring Boot`; has 2 future `OPEN` slots (IDs `1`, `2`) |
| `tutor.python@example.com` | `TUTOR` | Teaches `Python`, `Algorithms`; has 2 future `OPEN` slots (IDs `3`, `4`) |
| `learner1@example.com` | `LEARNER` | Sample learner 1 |
| `learner2@example.com` | `LEARNER` | Sample learner 2 |

## Endpoints

### Auth (Minimal)

- `POST /api/auth/register` — Register a `LEARNER` or `TUTOR` account and receive a JWT
- `POST /api/auth/login` — Authenticate with email/password and receive a JWT

### Session Requests (`/api/session-requests`, requires `Authorization: Bearer <token>`)

| Method & Path | Role | Description |
| --- | --- | --- |
| `POST /api/session-requests` | `LEARNER` | Create a `PENDING` request for a future `OPEN` slot (`{ "slotId": 1, "topic": "..." }`) |
| `GET /api/session-requests/me` | `LEARNER`, `TUTOR` | List own request history (optional `?status=PENDING\|CONFIRMED\|DECLINED\|CANCELLED\|COMPLETED`) |
| `POST /api/session-requests/{id}/accept` | Owning `TUTOR` | Accept `PENDING` request, mark slot `BOOKED`, notify learner (other `PENDING` requests stay `PENDING`; subsequent accepts return `409`) |
| `POST /api/session-requests/{id}/decline` | Owning `TUTOR` | Decline `PENDING` request and notify learner |
| `POST /api/session-requests/{id}/cancel` | Participant | Cancel `CONFIRMED` (either participant) or `PENDING` (learner only) before `startTime`; frees slot back to `OPEN` |
| `POST /api/session-requests/{id}/complete` | Owning `TUTOR` | Mark `CONFIRMED` session as `COMPLETED` after slot `endTime` |

### Status Transitions

- `PENDING` -> `CONFIRMED` | `DECLINED` | `CANCELLED`
- `CONFIRMED` -> `CANCELLED` | `COMPLETED`
- Invalid transitions return `409 Conflict` with `{ "timestamp", "status", "error", "message", "path" }`.

## Postman Collection

Import `postman_collection.json` into Postman to test login, creating requests, accepting/declining, cancelling, completing, and checking history.
