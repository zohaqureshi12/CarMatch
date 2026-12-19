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
| Email | Google Apps Script relay over HTTPS (OTP verification) |
| Image hosting | Cloudinary |
| API docs | springdoc-openapi (Swagger UI) |
| Testing | JUnit 5 + Mockito, H2, Testcontainers (real Postgres) |
| Backend hosting | Render (Docker multi-stage build) |
| Local dev | Docker Compose (app + PostgreSQL + Redis-compatible Valkey) |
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
        int otpAttempts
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
- `Swipe` has a unique constraint on `(session_id, car_id)` — a user can't swipe the same car twice in one session (enforced by the database). Sending the same swipe again returns the first one.
- A user can have only one `ACTIVE` session (unique partial index `uk_sessions_one_active_per_user`).
- All entities extend `BaseEntity`, which provides `id`, `createdAt`, `updatedAt`, and `isDeleted` (soft delete pattern).

---

## Core Features

- **Auth:** Register/login with JWT (the subject is the user id), email OTP verification (10-minute expiry, 5 wrong tries per code), resend OTP, BCrypt password hashing. Tokens are issued by `login` and `verify-otp`, not by `register`.
- **Rate limiting:** Auth endpoints are protected against brute-force and spam requests (limits under Known Limitations)
- **Account status:** Checked on every request. Deactivation and password changes revoke all refresh tokens.
- **Questionnaire:** 6 fixed preference questions (budget, fuel type, car type, seating, usage, transmission)
- **Swipe sessions:** LIKE/PASS per car, repeated swipes are safe, auto-completes after 20 swipes or after every approved car, or early with `POST /api/sessions/{id}/complete`
- **Recommendation engine:** Weighted scoring out of 115 points (budget 30, fuel type 25, car type 20, seating 15, usage 10, transmission 10, recency bonus 5)
- **Suggestions:** Top 3 liked cars re-ranked with generated natural-language reasoning
- **Browse/search:** Keyword search in brand and model (words in any order), filters (fuel/type/transmission/price/seats), pagination, sorting
- **History:** Past sessions, full session detail (answers + swipes + suggestions), all suggestions across sessions
- **Admin panel:** Car CRUD + approve/reject workflow, user management (list/deactivate/activate), admin-cannot-deactivate-admin safety check
- **Global exception handling:** Consistent `{status, message, data}` response envelope across all endpoints, including validation errors, auth errors (401 not logged in, 403 not allowed), and a generic 500 fallback
- **Dates:** Sent in UTC with offset, for example `2026-12-19T10:00:00Z`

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

   Or run everything in Docker with `docker compose up -d --build`. This needs no local Java.
4. API available at `http://localhost:8080`. Swagger UI at `http://localhost:8080/swagger-ui.html`.

> Note: the Docker database is a separate local one that starts with only the 50 seeded cars. It never touches production (Supabase).

The first admin account is created at startup from `ADMIN_EMAIL` and `ADMIN_PASSWORD` if there is no admin yet.

### Profiles

| Profile | Database | Settings come from |
|---|---|---|
| `dev` | Postgres from `docker-compose.yaml` | `.env`; a missing value stops the app from starting |
| `prod` | Supabase | Environment variables only; a missing one stops the app from starting |
| `test` | In-memory H2 | Dummy values, set automatically by `./mvnw test` |

### Allowed websites (CORS)

`CORS_ALLOWED_ORIGINS` lists the websites whose pages may call the API, comma-separated, for example `https://app.example.com`. Each entry must be an exact origin: no `*`, no path, no `/` at the end. With `dev` it defaults to `http://localhost:5173`. With `prod` it is required.

### Redis cache

Redis keeps copies of car searches, car details and analytics for 5 minutes. Postgres stays the source of truth.

| Cache | Holds | Evicted when an admin updates, deletes, approves or rejects a car |
|---|---|---|
| `car-search` | The first 5 pages of car searches with the frontend's page size (9), filtered by fuel, type or transmission | All of it |
| `car-detail` | One car | That car |
| `analytics-catalog` | Car counts for the admin analytics, also evicted when a car is created | All of it |
| `analytics-*` (the other six) | Analytics of user activity, one entry per period | Nothing: they expire after 5 minutes |

- **Not cached:** searches by text, price or seats (too many combinations), and anything about a user: logins, sessions, swipes, recommendations.
- **Without Redis the app still works.** It logs one warning a minute, answers from the database and tries Redis again after 30 seconds. `/api/health` does not look at Redis.
- **Page size:** if the frontend's page size changes, change `CarSearchCache.PAGE_SIZE` too, or searches are no longer cached.
- **Changing a cached class:** raise the version in `CacheConfig.PREFIX`, so entries in the old format are not read.
- **Turning it off:** set `SPRING_CACHE_TYPE=none`.

With the `dev` profile the log shows `No cache entry for key ...` for a miss and `Cache entry for key ... found` for a hit. In production, `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_CACHE=TRACE` shows the same.

### Demo data (local only)

The extra profile `demo-data` adds about 30 days of invented users, sessions and swipes, so the admin analytics have something to show.

```bash
SPRING_PROFILES_ACTIVE=dev,demo-data ./mvnw spring-boot:run
```
In PowerShell: `$env:SPRING_PROFILES_ACTIVE="dev,demo-data"; .\mvnw spring-boot:run`

- The users are named `demo<n>@example.invalid`. They have no valid password, so nobody can log in as them.
- It refuses to start together with `prod`, and only writes to a database on this machine.
- Starting again adds nothing. To get fresh dates, wipe first.

To wipe it (PowerShell, from the project folder). Real accounts and cars stay:

```powershell
Get-Content tools\demo-data\wipe.sql | docker exec -i carmatch-postgres sh -c 'psql -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d $POSTGRES_DB'
docker exec carmatch-redis valkey-cli FLUSHDB
```

The second command empties the local cache, or the old numbers stay for up to 5 minutes.

### Email setup

OTP emails are sent by a small Google Apps Script (`tools/email-relay/Code.gs`) that runs in a dedicated Gmail account. The app calls it over HTTPS with only the address and the 6-digit code. The wording of the email is in the script.

1. In `script.google.com`, signed in to that Gmail account, create a project and paste in `Code.gs`.
2. In **Project Settings > Script Properties**, add `RELAY_SECRET` with a random value of 32 characters or more.
3. Run `checkSetup` once and allow it to send email.
4. **Deploy > New deployment > Web app**, execute as **Me**, access **Anyone**. Copy the URL that ends in `/exec`.
5. Set `EMAIL_RELAY_URL` to that URL and `EMAIL_RELAY_SECRET` to the same secret.

To change the script later without changing the URL: **Deploy > Manage deployments > Edit > Version: New version**. To change the secret, update the script property and `EMAIL_RELAY_SECRET` together.

At startup the log shows `RELAY_OK` with the number of emails left today, or the reason it failed:

| Search the log for | Meaning |
|---|---|
| `RELAY_AUTH_FAILED` | `EMAIL_RELAY_SECRET` and `RELAY_SECRET` are different |
| `RELAY_QUOTA_EXCEEDED` | No emails left today |
| `RELAY_QUOTA_LOW` | Fewer than 20 emails left at startup |
| `RELAY_NOT_CONFIGURED` | `RELAY_SECRET` is missing or too short |
| `RELAY_REJECTED` | The script refused the address or the code |
| `RELAY_BAD_DEPLOYMENT` | Wrong URL, access is not "Anyone", or an old script version |
| `RELAY_UNAVAILABLE` | Timeout or Google error, after 3 attempts when sending |
| `EMAIL_QUEUE_FULL` | Too many emails waiting, one was dropped |

### Changing the database

Add a new file in `src/main/resources/db/migration` named `V<next number>__what_it_does.sql`. Never edit one that has already run.

---

## API Overview

All endpoints (except `/api/auth/**` and `/api/health`) require a `Bearer <JWT>` header.

| Area | Base path |
|---|---|
| Auth | `/api/auth/*` (register, login, verify-otp, resend-otp, refresh, logout) |
| User profile | `/api/users/me` |
| Cars (user) | `/api/cars/*` |
| Cars (admin) | `/api/admin/cars/*` (any status, without deleted cars) |
| Users (admin) | `/api/admin/users/*` |
| Analytics (admin) | `/api/admin/analytics/*` (totals, growth, engagement, cars, preferences, funnel) |
| Sessions/questionnaire | `/api/sessions/*` |
| Swipes | `/api/sessions/{id}/swipe` |
| Suggestions | `/api/sessions/{id}/suggestion` |
| Recommendations | `/api/sessions/{id}/recommendations` |
| History | `/api/history/*` |

Full interactive documentation is available via Swagger UI at `/swagger-ui.html`.

---

## Admin Analytics

Six `GET` endpoints under `/api/admin/analytics`, for admins only. `period` is `7d`, `30d` (default) or `all`; growth has no `all`, and totals has no period.

**The same for every number**

- **Who counts:** only accounts with the role `USER` that are not deleted. Admins and everything they do are left out. Deactivated users count. Test accounts cannot be told apart from real ones, so they count too.
- **Days** start at midnight in India (`Asia/Kolkata`). Times are stored and returned in UTC. `7d` is today and the 6 days before it.
- **Period:** a session belongs to the day it started, and its swipes, answers and suggestions go with it.
- **Rates** are percentages from 0 to 100 with one decimal, and 0 when there is nothing to divide by. The counts are always next to them: 100% of 1 session says little.
- **Age:** up to 5 minutes, see `generatedAt`. Car counts change at once when an admin changes a car.

| Endpoint | Number | What it counts | What to know |
|---|---|---|---|
| `/totals` | `users`, `verifiedUsers` | Registered accounts, and those that confirmed their email | Since the beginning |
| | `carsByStatus` | Cars per status | Deleted cars are only in `DELETED`, whatever their status was |
| | `sessions`, `swipes` | Active and completed sessions, all swipes | Sessions never expire, so an abandoned one stays active |
| `/growth` | `newUsers`, `newSessions` | Registrations and started sessions per day | Days without any are 0. Registrations include unverified accounts |
| `/engagement` | `completionRate` | Completed sessions / started sessions | Finishing early counts as completed. Sessions still in progress count as not completed |
| | `likeRate` | Likes / all swipes | |
| | `avgSwipesPerSession` | Swipes / started sessions | Includes sessions without a swipe. The maximum is 20 |
| `/cars` | `mostLiked`, `mostPassed` | The 10 cars with the most likes or passes | Users only swipe on cars recommended to them, so cars shown more often get more of both. Compare `likeRate` |
| | `mostSuggested` | Sessions in which the car was among the final 3 | Saved when the user opens the results, so unopened results are missing |
| | `available` | `false` if the car is deleted or not approved | Such cars stay in the list, because the swipes did happen |
| `/preferences` | `count`, `percent` | Sessions that gave this answer, as a share of sessions that answered the question | A user with 3 sessions counts 3 times. Answers nobody gave are 0 |
| `/funnel` | `registered` → `verified` → `startedSession` → `completedSession` | Users who **registered** in the period, and how far they have come by now | Each step requires the one before it. When somebody verified is not stored, so this is the state today |

---

## Known Limitations (Demo Tradeoffs)

- **Email delivery:** OTP emails are sent in the background through a Google Apps Script relay over HTTPS, because Render's free tier blocks SMTP. A free Gmail account can send about 100 emails a day this way. If an email fails, registration still succeeds and the user asks for a new code with `/api/auth/resend-otp`.
- **Rate limiting is per IP and in memory:** `/api/auth/*` is limited with Bucket4j. Limits reset on restart. Behind a proxy all users share one limit until `CLIENT_IP_TRUSTED_HOPS` is set to the number of trusted `X-Forwarded-For` entries, counted from the right. A value that is too high lets clients fake their address, so check the real headers first.
- **Cached cars can be out of date for up to 5 minutes** in three cases: Redis could not be reached when an admin changed a car, a search that started just before the change stored its result just after it, or the car was changed directly in the database (SQL or a migration). Normal admin changes show at once.
- **Account enumeration:** `register`, `resend-otp` and `verify-otp` reveal whether an email is registered (404 or 409). This is a deliberate trade-off for clear messages in the demo. Per-IP rate limits (10 per hour, 3 per 10 minutes and 10 per 10 minutes) slow down mass checking but do not prevent it. `login` does not reveal it.
- **Changed email addresses are not verified:** A new address only has to be unused.
- **Cold starts:** The Render backend is on a free tier and spins down after inactivity, causing a delay on the first request after idle time. A keep-alive ping (UptimeRobot) mitigates this for demo purposes.

## Testing

Run everything with `./mvnw test`. Tests never connect to a real database.

- **Unit tests** (JUnit 5 + Mockito) cover the auth, session, swipe, suggestion and recommendation logic, including duplicate swipes, invalid questionnaire answers, scoring edge cases, and auto-completion at 20 swipes.
- **API tests** (`com.carmatch.api`) call the real endpoints without a test transaction, so missing transactions in the app show up.
- **Email tests** mock the relay, and the `test` profile uses a fake sender, so no email is ever sent.
- **Cache tests** (`com.carmatch.cache`) cover hits, evictions and a Redis that is down. `RedisCacheTest` uses a throwaway Valkey 8 container, also skipped when Docker is not running.
- **Analytics tests:** `AnalyticsQueryTest` checks every endpoint on a real Postgres against numbers counted by hand, and that an empty database gives zeros. `DemoDataSeederTest` creates and wipes the demo data. Both are skipped when Docker is not running.
- **`PostgresMigrationTest`** and **`DuplicateSessionMigrationTest`** run the real Flyway migrations on a throwaway Postgres 17 container, including simultaneous requests. They are skipped when Docker is not running.
