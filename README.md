# CarMatch

A Tinder-style car recommendation app for the Indian market: answer six questions, swipe through up to 20 cars, get a shortlist of three. This repository is the Spring Boot backend.

**[Live app](https://carmatch12.vercel.app)** · **[API health](https://carmatch-6bo2.onrender.com/api/health)** · **[API docs (Swagger UI)](https://carmatch-6bo2.onrender.com/swagger-ui.html)** · **[Frontend repo](https://github.com/zohaqureshi12/CarMatch-Frontend)**

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.2.5, Spring Security 6, Spring Data JPA |
| Database | PostgreSQL 17, Flyway migrations |
| Cache | Valkey 8 (Redis-compatible) |
| Auth | JWT access tokens, rotating refresh tokens, email verification codes |
| Tests | JUnit 5, Mockito, H2, Testcontainers |
| Frontend | React 19, Vite ([separate repo](https://github.com/zohaqureshi12/CarMatch-Frontend)) |
| Hosting | Render, Supabase, Vercel, Cloudinary, all on free tiers |

## Screenshots

| Home | Swipe |
|---|---|
| ![Home page with a car card and the latest sessions](docs/screenshots/home.png) | ![Swipe page showing a car and how it fits the answers](docs/screenshots/swipe.png) |
| **Shortlist** | **Admin analytics (demo data)** |
| ![Shortlist of three cars ranked by match percentage](docs/screenshots/shortlist.png) | ![Analytics page with totals, a growth chart and a funnel](docs/screenshots/admin-analytics.png) |

## Features

**Users**

- Register with an emailed 6-digit code, log in, edit the profile, change the password
- Answer six questions: budget, fuel, car type, seats, main use, transmission
- Like or pass on up to 20 recommended cars, or finish early
- Get a ranked shortlist with a match percentage and a sentence explaining each car
- Browse and search cars with filters, sorting and paging
- See past sessions, their answers, swipes and shortlists

**Admins**

- Add, edit, delete, approve and reject cars, and upload car photos
- List users, deactivate and reactivate them
- See analytics: totals, growth, engagement, popular cars, preferences and a registration funnel

## Architecture

```mermaid
flowchart LR
    Browser["Browser"] --> Frontend["React app<br/>Vercel"]
    Frontend -->|"REST + JWT over HTTPS"| API["Spring Boot API<br/>Render (Docker)"]
    API -->|"session pooler"| DB[("PostgreSQL<br/>Supabase")]
    API -->|"cache-aside"| Cache[("Valkey<br/>Render Key Value")]
    API -->|"address + code over HTTPS"| Relay["Email relay<br/>Google Apps Script"]
    Relay --> Inbox["User's inbox"]
    API -->|"admin photo upload"| Images["Cloudinary"]
    Browser -->|"car photos"| Images
    Monitor["UptimeRobot"] -->|"GET /api/health"| API
```

**A request, step by step:** the React app calls the API with a JWT in the `Authorization` header. The rate limiter checks auth endpoints first. A security filter then verifies the token and loads the user, so a deactivated account is refused at once. The controller passes the request to a service, which reads car pages and analytics from the cache when it can, and everything else from Postgres. Almost every answer, including errors, has the same JSON shape: `status`, `message`, `data`. Dates are sent in UTC.

## Recommendation engine

This is rule-based scoring, not machine learning. Each approved car gets points for each answer it fits, out of 115:

| Criterion | Points | When a car gets them |
|---|---|---|
| Budget | 30 | The price is inside the chosen band: under ₹5 lakh, ₹5 to 10 lakh, ₹10 to 20 lakh, ₹20 lakh and above |
| Fuel type | 25 | Same fuel, or no preference |
| Car type | 20 | Same type, or no preference |
| Seats | 15 | At least as many seats as needed |
| Main use | 10 | Same use: city, highway or mixed |
| Transmission | 10 | Same transmission, or no preference |
| Recent model | 5 | Model year is at most 3 years ago |
| **Total** | **115** | |

- **All or nothing:** a criterion gives all its points or none. The match percentage is `score / 115`, so a car that only misses the budget scores 85 of 115, or 74%.
- **No preference** (`NO_PREFERENCE`) gives every car the full points for that question. It is offered for fuel, car type and transmission.
- **The deck** is the 20 cars with the highest scores. Cars with equal scores are ordered by id, so the order never changes between requests.
- **The shortlist** is built when the session is completed and the user opens the results. The liked cars are scored again with the same rules, and the top 3 are saved with their rank, score and a sentence that explains the match. It needs at least one liked car.

## Key engineering decisions

| Decision | Why |
|---|---|
| **Flyway with `ddl-auto=validate`** | The schema only changes through reviewed SQL files. Hibernate refuses to start if the entities do not match it. |
| **Testcontainers next to H2** | H2 keeps most tests fast and free of Docker. Migrations, native SQL, partial indexes and locking are tested on a real Postgres 17, because H2 cannot prove them. |
| **JWT with the user id as subject, single-use refresh tokens** | An id stays valid when the email changes. Each refresh replaces the token, so a used one is worthless, and of several simultaneous refreshes only one succeeds. |
| **Account status checked on every request** | A JWT alone would keep working after a deactivation. It costs one lookup by primary key per request. |
| **Limits on verification codes** | A code expires after 10 minutes and allows 5 wrong tries. The user row is locked while checking, so parallel guesses are all counted. |
| **Per-IP rate limits behind a proxy** | Clients can fake the start of `X-Forwarded-For`, so addresses are counted from the right. `CLIENT_IP_TRUSTED_HOPS` says how many proxies to trust. |
| **Row locks and one active session per user** | Swipes lock their session, so fast double taps cannot pass the limit or save twice. A partial unique index stops two simultaneous starts. |
| **Cache-aside that may fail** | Car pages and analytics are cached for 5 minutes. If Redis is down, the app uses the database and tries again after 30 seconds. See [docs/caching.md](docs/caching.md). |
| **An email relay instead of SMTP** | Render's free tier blocks SMTP ports. A small Google Apps Script sends the code and is called over HTTPS. See [docs/email-relay.md](docs/email-relay.md). |
| **Row level security with no policies** | Supabase can publish tables through its own API. With RLS on and no policies that API sees no rows, while the backend connects as the owner and is not affected. |
| **Analytics in native SQL, with days in `Asia/Kolkata`** | Postgres does the counting, and a day starts at midnight for the users, not in UTC. See [docs/analytics.md](docs/analytics.md). |

## Data model

```mermaid
erDiagram
    USERS ||--o{ SESSIONS : starts
    USERS ||--o{ REFRESH_TOKENS : has
    SESSIONS ||--o{ USER_RESPONSES : contains
    SESSIONS ||--o{ SWIPES : contains
    SESSIONS ||--o{ SUGGESTIONS : produces
    CARS ||--o{ SWIPES : "is swiped in"
    CARS ||--o{ SUGGESTIONS : "is suggested in"

    USERS {
        bigint id PK
        varchar name
        varchar email UK
        varchar password "BCrypt hash"
        varchar role "USER or ADMIN"
        boolean is_active
        boolean is_email_verified
        varchar otp
        timestamp otp_expiry
        integer otp_attempts
    }
    REFRESH_TOKENS {
        bigint id PK
        bigint user_id FK
        varchar token UK
        timestamp expiry_date
    }
    CARS {
        bigint id PK
        varchar brand
        varchar model
        integer year
        double price
        varchar fuel_type
        varchar transmission
        varchar car_type
        integer seating_capacity
        varchar usage_type
        double mileage
        text description
        varchar image_url
        varchar status "PENDING, APPROVED, REJECTED or INACTIVE"
        bigint approved_by
    }
    SESSIONS {
        bigint id PK
        bigint user_id FK
        varchar status "ACTIVE or COMPLETED"
        timestamp started_at
        timestamp completed_at
    }
    USER_RESPONSES {
        bigint id PK
        bigint session_id FK
        varchar question_key
        varchar answer_value
    }
    SWIPES {
        bigint id PK
        bigint session_id FK
        bigint car_id FK
        varchar direction "LIKE or PASS"
        timestamp swiped_at
    }
    SUGGESTIONS {
        bigint id PK
        bigint session_id FK
        bigint car_id FK
        double score
        integer rank_position
        text reasoning
    }
```

- Every table also has `created_at`, `updated_at` and `is_deleted`.
- `(session_id, car_id)` is unique in `SWIPES`. Sending the same swipe again returns the first one.
- A user can have one `ACTIVE` session, enforced by the index `uk_sessions_one_active_per_user`.

## API overview

**Public** needs no login. **User** needs a JWT from any account. **Admin** needs a JWT from an admin account. Request and response details are in the [Swagger UI](https://carmatch-6bo2.onrender.com/swagger-ui.html), path `/swagger-ui.html`.

| Area | Method | Path | Access |
|---|---|---|---|
| **Health** | GET | `/api/health` | Public |
| **Auth** | POST | `/api/auth/register` | Public |
| | POST | `/api/auth/verify-otp` | Public |
| | POST | `/api/auth/resend-otp` | Public |
| | POST | `/api/auth/login` | Public |
| | POST | `/api/auth/refresh` | Public |
| | POST | `/api/auth/logout` | Public |
| **Profile** | GET, PUT | `/api/users/me` | User |
| | PATCH | `/api/users/me/change-password` | User |
| **Cars** | GET | `/api/cars` (search, filter, sort, page) | User |
| | GET | `/api/cars/{id}` | User |
| **Sessions** | GET | `/api/sessions/questions` | User |
| | POST | `/api/sessions/start` | User |
| | GET | `/api/sessions/{id}` | User |
| | POST | `/api/sessions/{id}/responses` | User |
| | POST | `/api/sessions/{id}/complete` | User |
| **Recommendations** | GET | `/api/sessions/{id}/recommendations` | User |
| **Swipes** | POST | `/api/sessions/{id}/swipe` | User |
| | GET | `/api/sessions/{id}/swipes` | User |
| **Shortlist** | GET | `/api/sessions/{id}/suggestion` | User |
| **History** | GET | `/api/history/sessions` | User |
| | GET | `/api/history/sessions/{id}` | User |
| | GET | `/api/history/suggestions` | User |
| **Admin: cars** | GET, POST | `/api/admin/cars` | Admin |
| | GET | `/api/admin/cars/pending` | Admin |
| | GET, PUT, DELETE | `/api/admin/cars/{id}` | Admin |
| | PATCH | `/api/admin/cars/{id}/approve` | Admin |
| | PATCH | `/api/admin/cars/{id}/reject` | Admin |
| | POST | `/api/admin/cars/upload-image` | Admin |
| **Admin: users** | GET | `/api/admin/users` | Admin |
| | GET | `/api/admin/users/{id}` | Admin |
| | PATCH | `/api/admin/users/{id}/activate` | Admin |
| | PATCH | `/api/admin/users/{id}/deactivate` | Admin |
| **Admin: analytics** | GET | `/api/admin/analytics/totals` | Admin |
| | GET | `/api/admin/analytics/growth` | Admin |
| | GET | `/api/admin/analytics/engagement` | Admin |
| | GET | `/api/admin/analytics/cars` | Admin |
| | GET | `/api/admin/analytics/preferences` | Admin |
| | GET | `/api/admin/analytics/funnel` | Admin |

Users can only open their own sessions, swipes and shortlists.

## Running locally

You need Java 21 and Docker.

1. Copy the settings template and fill in the placeholders. `.env` is gitignored; never commit it.
   ```bash
   cp src/main/resources/application.properties.example .env
   ```
   The names are listed under [Deployment](#deployment), and the file explains each one. The app stops at startup and names any required one that is missing.
2. Deploy the email relay once and enter its settings, as described in [docs/email-relay.md](docs/email-relay.md).
3. Start Postgres and Valkey. Postgres uses port 5434, so it does not clash with one you already run.
   ```bash
   docker compose up -d postgres redis
   ```
4. Start the app. On the first start Flyway creates the tables and adds 50 cars.
   ```bash
   SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
   ```
   In PowerShell:
   ```powershell
   $env:SPRING_PROFILES_ACTIVE="dev"; .\mvnw spring-boot:run
   ```
5. Open `http://localhost:8080/swagger-ui.html`.

To run everything in Docker instead, without a local Java, use `docker compose up -d --build`. If there is no admin yet, one is created at startup from `ADMIN_EMAIL` and `ADMIN_PASSWORD`.

### Profiles

| Profile | Use | Settings |
|---|---|---|
| `dev` | Local work | Postgres and Valkey from `docker-compose.yaml`, values from `.env` |
| `prod` | Render | Environment variables only |
| `test` | `./mvnw test` | H2 in memory and dummy values, set automatically |
| `demo-data` | Added to `dev` | Creates about 30 days of invented users, sessions and swipes |

### Demo data

Start with both profiles to give the admin analytics something to show:

```bash
SPRING_PROFILES_ACTIVE=dev,demo-data ./mvnw spring-boot:run
```

The invented users cannot log in. The profile refuses to run together with `prod` or against a database on another machine. Starting it again adds nothing.

To remove the demo data and empty the local cache, in PowerShell. Real accounts and cars stay:

```powershell
Get-Content tools\demo-data\wipe.sql | docker exec -i carmatch-postgres sh -c 'psql -v ON_ERROR_STOP=1 -U $POSTGRES_USER -d $POSTGRES_DB'
docker exec carmatch-redis valkey-cli FLUSHDB
```

### Changing the database

Add a new file in `src/main/resources/db/migration` named `V<next number>__what_it_does.sql`. Never edit one that has already run.

## Testing

```bash
./mvnw test
```

**325 tests**, all passing. Without Docker, 294 run and the 31 that need containers are skipped. No test connects to a real database or sends an email.

| Kind | What it covers |
|---|---|
| Unit tests | Scoring, budget bands, shortlist text, swipes, sessions, auth, rate limits |
| API tests on H2 | Real endpoints without a surrounding test transaction: login, token rotation, access rules, errors, CORS |
| Testcontainers, Postgres 17 | The real migrations, simultaneous requests, car search, every analytics query, demo data |
| Testcontainers, Valkey 8 | Cached values, expiry and evictions on a real server |

## Deployment

| Part | Where |
|---|---|
| API | Render web service, built from the [`Dockerfile`](Dockerfile) |
| Database | Supabase Postgres through the session pooler |
| Cache | Render Key Value |
| Frontend | Vercel |
| Monitoring | UptimeRobot calls `/api/health`, which answers 503 when the database cannot be reached |

**Environment variables** (names only; they are explained in [`application.properties.example`](src/main/resources/application.properties.example)):

| Purpose | Names |
|---|---|
| Profile | `SPRING_PROFILES_ACTIVE` |
| Database | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` |
| Cache | `REDIS_URL` |
| Tokens | `JWT_SECRET` |
| First admin | `ADMIN_EMAIL`, `ADMIN_PASSWORD` |
| Email relay | `EMAIL_RELAY_URL`, `EMAIL_RELAY_SECRET` |
| Images | `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` |
| Browser access | `CORS_ALLOWED_ORIGINS`: exact origins, separated by commas, no `*` |
| Rate limiting (optional) | `CLIENT_IP_TRUSTED_HOPS` |

**Release order:** backend first, then frontend, so the new frontend never calls an endpoint that does not exist yet. Until the frontend follows, the old one talks to the new backend, so API changes have to keep it working. Flyway runs new migrations when the backend starts.

## Known limitations and trade-offs

- **Cold starts:** the API is on Render's free tier, which stops idle services. The first request after that is slow. The UptimeRobot ping is there to keep it awake.
- **Email quota:** a free Gmail account can send about 100 emails a day through the relay. If an email fails, the registration still succeeds and the user can ask for a new code.
- **Account enumeration:** `register`, `resend-otp` and `verify-otp` reveal whether an email is registered. This is a deliberate trade-off for clear messages in the demo. Rate limits per IP (10 an hour, 3 per 10 minutes and 10 per 10 minutes) slow down mass checking but do not prevent it. `login` does not reveal it.
- **Public API docs:** Swagger UI is public on purpose. Every protected endpoint still requires a JWT.
- **Access tokens last 24 hours:** logging out or changing the password revokes refresh tokens, but an access token already issued works until it expires. Deactivating an account blocks it at once.
- **Rate limits are in memory:** they cover `/api/auth/*` except `logout`, and reset on restart. If `CLIENT_IP_TRUSTED_HOPS` is too low, all users share one limit. If it is too high, clients can fake their address.
- **Cached data:** analytics can be 5 minutes old. Admin changes to cars show at once, with three rare exceptions listed in [docs/caching.md](docs/caching.md).
- **Search is simple:** each word must appear in the brand or model, in any order, and only the first 5 words count. There is no typo tolerance or ranking, joined words like "tatanexon" find nothing, and very short words match loosely.
- **Changed email addresses are not verified:** a new address only has to be unused.

## Credits

Car photos come from Wikimedia Commons. Authors and licences are listed in [CREDITS.md](CREDITS.md).

Author: Zoha Qureshi
