# CarMatch

**AI-Powered Car Recommendation REST API** — a Tinder-style car matching platform for the India market, built with Spring Boot.

Users answer a short questionnaire about their car preferences, swipe LIKE/PASS on car cards, and receive ranked suggestions with human-readable reasoning explaining *why* each car was recommended.

Live deployment:
- **API:** https://carmatch-6bo2.onrender.com
- **Frontend:** https://car-match-test.vercel.app

> Note: the backend is hosted on Render's free tier, which spins down after inactivity. The first request after idle time may take 30-50 seconds to respond.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 3.2.5 |
| Database | PostgreSQL 17 (Supabase in production, Docker locally) |
| Migrations | Flyway |
| ORM | Spring Data JPA / Hibernate |
| Auth | Spring Security 6 + JWT (jjwt 0.12.3) |
| Email | Gmail API over HTTPS (OTP verification) |
| Image hosting | Cloudinary |
| API docs | springdoc-openapi (Swagger UI) |
| Testing | JUnit 5 + Mockito, H2, Testcontainers (real Postgres) |
| Backend hosting | Render (Docker multi-stage build) |
| Frontend | React (single-file app, built via Antigravity AI agent) |
| Frontend hosting | Vercel |

---

## Entity-Relationship Diagram

```mermaid
erDiagram
    USER ||--o{ SESSION : starts
    SESSION ||--o{ USER_RESPONSE : contains
    SESSION ||--o{ SWIPE : contains
    SESSION ||--o{ SUGGESTION : produces
    CAR ||--o{ SWIPE : "swiped in"
    CAR ||--o{ SUGGESTION : "suggested in"

    USER {
        Long id PK
        String name
        String email UK
        String password
        Role role
        Boolean isActive
        Boolean isEmailVerified
        String otp
        LocalDateTime otpExpiry
    }

    CAR {
        Long id PK
        String brand
        String model
        Integer year
        Double price
        FuelType fuelType
        TransmissionType transmission
        CarType carType
        Integer seatingCapacity
        UsageType usageType
        Double mileage
        String description
        String imageUrl
        CarStatus status
        Boolean isDeleted
    }

    SESSION {
        Long id PK
        Long user_id FK
        SessionStatus status
        LocalDateTime startedAt
        LocalDateTime completedAt
    }

    USER_RESPONSE {
        Long id PK
        Long session_id FK
        String questionKey
        String answerValue
    }

    SWIPE {
        Long id PK
        Long session_id FK
        Long car_id FK
        SwipeDirection direction
        LocalDateTime swipedAt
    }

    SUGGESTION {
        Long id PK
        Long session_id FK
        Long car_id FK
        Double score
        Integer rankPosition
        String reasoning
    }
```

**Key relationship notes:**
- `Car` has **no direct link to `User`** — cars are only connected to users indirectly, through `Swipe` and `Suggestion` records tied to a `Session`.
- `Swipe` has a unique constraint on `(session_id, car_id)` — a user can't swipe the same car twice in one session (enforced at both the application layer and the database).
- All entities extend `BaseEntity`, which provides `id`, `createdAt`, `updatedAt`, and `isDeleted` (soft delete pattern).

---

## Core Features

- **Auth:** Register/login with JWT, email OTP verification (10-minute expiry), resend OTP, BCrypt password hashing
- **Questionnaire:** 6 fixed preference questions (budget, fuel type, car type, seating, usage, transmission)
- **Swipe sessions:** LIKE/PASS per car, duplicate-swipe protection, auto-completes at 20 swipes
- **Recommendation engine:** Weighted scoring out of 115 points (budget 30, fuel type 25, car type 20, seating 15, usage 10, transmission 10, recency bonus 5)
- **Suggestions:** Top 3 liked cars re-ranked with generated natural-language reasoning
- **Browse/search:** Keyword search, filters (fuel/type/transmission/price/seats), pagination, sorting
- **History:** Past sessions, full session detail (answers + swipes + suggestions), all suggestions across sessions
- **Admin panel:** Car CRUD + approve/reject workflow, user management (list/deactivate/activate), admin-cannot-deactivate-admin safety check
- **Global exception handling:** Consistent `{status, message, data}` response envelope across all endpoints, including validation errors, auth errors, and a generic 500 fallback

---

## Getting Started (Local Development)

You need Java 21 and Docker.

1. Create your local settings file and fill in the placeholders. `.env` is gitignored; never commit real secrets.
   ```bash
   cp src/main/resources/application.properties.example .env
   ```
2. Start the databases. Postgres listens on port 5434 so it does not clash with one you already run.
   ```bash
   docker compose up -d postgres redis
   ```
3. Run the app with the `dev` profile. Flyway creates the tables and adds the 50 cars on the first start.
   ```bash
   SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
   ```
   In PowerShell: `$env:SPRING_PROFILES_ACTIVE="dev"; .\mvnw spring-boot:run`

   Or run everything in Docker with `docker compose up -d --build`.
4. API available at `http://localhost:8080`. Swagger UI at `http://localhost:8080/swagger-ui.html`.

The first admin account is created at startup from `ADMIN_EMAIL` and `ADMIN_PASSWORD` if there is no admin yet.

### Profiles

| Profile | Database | Settings come from |
|---|---|---|
| `dev` | Postgres from `docker-compose.yaml` | `.env`; a missing value stops the app from starting |
| `prod` | Supabase | Environment variables only; a missing one stops the app from starting |
| `test` | In-memory H2 | Dummy values, set automatically by `./mvnw test` |

### Email setup

OTP emails need a Gmail account and a Google OAuth client of type "Desktop app" with only the `gmail.send` scope. Publish the OAuth app ("In production") before creating the token, otherwise the token expires after 7 days. Then run this in your own terminal and put the result in `.env`:

```powershell
java tools\gmail-token\GmailTokenTool.java
```

At startup the log shows `GMAIL_TOKEN_OK` or the reason it failed:

| Search the log for | Meaning |
|---|---|
| `GMAIL_REFRESH_TOKEN_INVALID` | Token expired or revoked: run the tool again and update `GMAIL_REFRESH_TOKEN` |
| `GMAIL_CLIENT_INVALID` | Wrong client ID or secret |
| `GMAIL_TOKEN_FAILED` | Google refused the token request for another reason, shown in the line |
| `GMAIL_SEND_FAILED` | Gmail refused the email, for example a missing permission |
| `GMAIL_UNAVAILABLE` | Timeout, rate limit or Google error, after 3 attempts |
| `EMAIL_QUEUE_FULL` | Too many emails waiting, one was dropped |

### Changing the database

Add a new file in `src/main/resources/db/migration` named `V<next number>__what_it_does.sql`. Never edit one that has already run.

---

## API Overview

All endpoints (except `/api/auth/**` and `/api/health`) require a `Bearer <JWT>` header.

| Area | Base path |
|---|---|
| Auth | `/api/auth/*` (register, login, verify-otp, resend-otp) |
| User profile | `/api/users/me` |
| Cars (user) | `/api/cars/*` |
| Cars (admin) | `/api/admin/cars/*` |
| Users (admin) | `/api/admin/users/*` |
| Sessions/questionnaire | `/api/sessions/*` |
| Swipes | `/api/sessions/{id}/swipe` |
| Suggestions | `/api/sessions/{id}/suggestion` |
| Recommendations | `/api/sessions/{id}/recommendations` |
| History | `/api/history/*` |

Full interactive documentation is available via Swagger UI at `/swagger-ui.html`.

---

## Known Limitations (Demo Tradeoffs)

- **Email delivery:** OTP emails are sent in the background through the Gmail API over HTTPS, because Render's free tier blocks SMTP. A personal Gmail account can send about 500 emails a day. If an email fails, registration still succeeds and the user asks for a new code with `/api/auth/resend-otp`.
- **Rate limiting is per IP and in memory:** `/api/auth/*` is limited with Bucket4j. Limits reset on restart, and the app does not yet read the client's address from Render's proxy, so users there may share one limit.
- **Cold starts:** The Render backend is on a free tier and spins down after inactivity, causing a delay on the first request after idle time. A keep-alive ping (UptimeRobot) mitigates this for demo purposes.

## Testing

Run everything with `./mvnw test`. Tests never connect to a real database.

- **Unit tests** (JUnit 5 + Mockito) cover the auth, session, swipe, suggestion and recommendation logic, including duplicate swipes, invalid questionnaire answers, scoring edge cases, and auto-completion at 20 swipes.
- **Email tests** mock Google, and the `test` profile uses a fake sender, so no email is ever sent.
- **`PostgresMigrationTest`** runs the real Flyway migrations on a throwaway Postgres 17 container. It is skipped when Docker is not running.
