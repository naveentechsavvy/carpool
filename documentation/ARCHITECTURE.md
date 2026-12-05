# Carpooling App – Architecture (Phase 1)

Temporary name: **Carpooling App**. The app name, logo and colours are configuration, not code
(see "Branding" below). Implemented with Spring Boot 4.2, Flutter 3.44 and Angular 22.

## 1. System overview

```
 ┌──────────────┐      HTTPS/JSON + JWT       ┌────────────────────────────┐
 │ Flutter app  │ ──────────────────────────▶ │                            │
 │ (Android/iOS)│ ◀── STOMP over WebSocket ── │   Spring Boot backend      │
 └──────┬───────┘                             │   (modular monolith)       │
        │ FCM push                            │   Java 21, port 8081       │
        ▼                                     │                            │
 ┌──────────────┐      HTTPS/JSON + JWT       │  auth · user · vehicle ·   │
 │ Firebase     │                             │  trip · search · booking · │
 │ (OTP + FCM)  │      ┌──────────────┐       │  chat · notification ·     │
 └──────────────┘      │ Angular admin│ ────▶ │  payment · safety · admin  │
                       │ (port 4300)  │       └───┬─────────┬────────┬─────┘
                       └──────────────┘           │         │        │
                         ┌────────────────────────┘         │        └──────────────┐
                         ▼                                  ▼                       ▼
            ┌────────────────────────────┐   ┌───────────────────┐   ┌──────────────────────┐
            │ dating-postgres (EXISTING) │   │ carpool-valkey    │   │ carpool-minio        │
            │  └─ carpooling_db (NEW)    │   │ cache, rate limit │   │ private documents,   │
            │     schema "carpool"       │   │ OTP attempts      │   │ photos (presigned)   │
            │     PostGIS 3.5            │   └───────────────────┘   └──────────────────────┘
            └────────────────────────────┘
   External: Razorpay (test mode) · OSRM / Google routing · Nominatim / Google geocoding
```

**Why a modular monolith, not microservices:** one team and one database, with booking and payment
needing transactions that span modules. Each module is its own package, so a module can be split out
later if that is ever needed.

## 2. Repository layout

```
carpooling-app/
├── backend/          Spring Boot (Maven)
├── mobile/           Flutter (Android + iOS)
├── admin/            Angular admin dashboard
├── infrastructure/   docker-compose (Valkey, MinIO), DB setup scripts, .env.example
└── documentation/    architecture, API notes, decisions
```

### Backend packages (the requested layers)

```
com.carpooling
├── config/        AppProperties (all app.* settings), WebConfig, WebSocketConfig (STOMP), AdminBootstrap
├── security/      SecurityConfig (filter chain, CORS, BCrypt), JwtConfig, TokenService,
│                  ActiveAccountFilter, RateLimiter (Valkey), @CurrentUserId resolver
├── exception/     ApiException, ApiError, GlobalExceptionHandler
├── validation/    PhoneNumbers, @StrongPassword, FileValidator (magic bytes)
├── entity/        JPA entities (one per table)
├── repository/    Spring Data repositories + TripGeoRepository (all PostGIS SQL) + ChatQueryRepository
├── dto/           request/response records grouped per feature (AuthDtos, TripDtos, BookingDtos…)
├── mapper/        entity → DTO mapping with batch loading (no N+1 queries)
├── service/       business logic: Auth, User, Driver, Vehicle, Trip, Search, Booking, Review, Chat,
│                  Notification (+ dispatcher), Payment, Safety, Admin, TripScheduler
├── integration/   external systems: StorageService (MinIO), RoutingClient (OSRM),
│                  GeocodingClient (Nominatim), RazorpayClient, FcmClient, FirebaseIdTokenVerifier
└── controller/    REST + STOMP endpoints; controller/admin/ for /api/v1/admin/**
```

Calls to slow external services (routing, Razorpay, FCM) happen **outside** database transactions;
notifications and refunds are dispatched **after commit**, so a rolled-back action never notifies or
refunds anyone.

Every feature uses the requested layers: `controller → service → repository`, with `entity`,
`dto` and `mapper`. Controllers never return entities.

## 3. Key design decisions

### 3.1 Authentication
- Phone number plus password. The phone is verified with an OTP before the account is activated.
- Passwords are hashed with **BCrypt** (Spring Security, cost 12). They are never stored in plain text.
- **Access JWT** (15 min) plus a **refresh token** (30 days). The refresh token is rotated on every
  use and stored only as a SHA-256 hash in `refresh_tokens`. Logout revokes it.
- **OTP provider interface** with two implementations:
  - `firebase`: the app verifies the phone with Firebase and sends the Firebase ID token to the
    backend. The backend checks it with the Firebase Admin SDK.
  - `dev`: the backend generates a 6-digit OTP and stores only its hash in Valkey with a 5-minute
    TTL and a limit on attempts. In the `dev` profile only, the OTP is written to the log.
    This profile can never be active in production.
- Rate limits (Valkey counters) on login, OTP send/verify and password reset.
- Roles: `USER` and `ADMIN`. "Driver" is not a separate account. It is a capability that is unlocked
  once a user has a driver verification and an approved vehicle, so one account can be both
  driver and passenger.

### 3.2 Location and matching (PostGIS)
- Columns use `geography(Point,4326)` for pickup, destination and stops, and
  `geography(LineString,4326)` for the trip route. All of them have **GiST indexes**.
- **Geographic distance** (straight line, in the database): `ST_DWithin` and `ST_Distance`.
- **Road distance/duration** (real roads): from a `RoutingProvider` (OSRM by default, Google as an
  option). It is fetched when a trip is created and stored on the trip (`route_distance_m`,
  `route_duration_s`, `route` polyline). These two kinds of number are labelled separately
  everywhere.
- **Matching query (Phase 4)**: a trip matches when
  1. `ST_DWithin(route, passenger_pickup, :radius)` and `ST_DWithin(route, passenger_drop, :radius)`
  2. **the direction is correct**: `ST_LineLocatePoint(route::geometry, pickup::geometry)` <
     `ST_LineLocatePoint(route::geometry, drop::geometry)`
  3. the date and time window match, `status = PUBLISHED`, `seats_available >= :seats`, and the driver
     is not blocked by or blocking the passenger.
  Results are ranked by pickup detour distance (`ST_Distance`). The radius is configurable.

### 3.3 Booking and overbooking prevention
Statuses: `PENDING → ACCEPTED → COMPLETED`, or `PENDING → REJECTED`, or
`PENDING|ACCEPTED → CANCELLED`.
- Seats are reserved **when the driver accepts**, using one atomic conditional update inside the
  transaction:
  `UPDATE trips SET seats_available = seats_available - :n WHERE id = :id AND seats_available >= :n`.
  If 0 rows are updated, the trip is full and the accept fails.
- There is also a `CHECK (seats_available >= 0)` in the database as a last line of defence.
- **Duplicate requests**: a partial unique index on `bookings(trip_id, passenger_id) WHERE status IN
  ('PENDING','ACCEPTED')`, plus an optional `Idempotency-Key` header.
- Cancelling an accepted booking gives the seats back in the same transaction. Cancellation rules
  (cut-off time, refund percentage) are configuration.

### 3.4 Chat and notifications
- STOMP over Spring WebSocket. The JWT is checked on the STOMP `CONNECT` frame.
- A conversation **is a booking**: only the driver and that booking's passenger can subscribe or
  send, and only while the booking is ACCEPTED (or PENDING, if you want pre-booking questions).
  This means no separate "conversations" table is needed.
- Notifications are saved to `notifications` (history and unread count). FCM push is sent **after the
  transaction commits** (`@TransactionalEventListener`), so a rolled-back booking never sends a push.
  Device tokens are stored in `device_tokens`.
- Single-node in-memory broker for now. Scaling out later would need a broker relay.

### 3.5 Payments (Razorpay, test mode)
- The backend creates the Razorpay **order** (the amount comes from the database, never from the app).
  The app opens checkout, and the backend **verifies the HMAC signature** and also processes the
  **webhook** (also signature-verified) as the source of truth.
- No card data ever touches our servers. Live keys are rejected unless explicitly enabled.
- ⚠️ **Business decision needed later:** paying drivers out requires Razorpay Route (KYC and a
  business account). Until then, payments are recorded as passenger → platform.

### 3.6 Files (MinIO)
- Private bucket. Uploads go through the backend, which checks the size limit, an allow-list of
  types (JPEG, PNG, PDF) using **magic bytes** rather than only the file extension, and replaces the
  filename with a random UUID. Downloads use short-lived presigned URLs.

### 3.7 Verification honesty
- `verified` badges come **only** from `driver_verifications.status = APPROVED` /
  `vehicles.verification_status = APPROVED`, which are set by an admin action that is recorded in
  `audit_logs`.

## 4. Database entities (Flyway-managed, schema `carpool`)

| Table | Purpose / notes |
|---|---|
| `users` | phone (unique), email (unique, nullable), password_hash, role, status (PENDING_VERIFICATION/ACTIVE/DEACTIVATED/SUSPENDED), phone_verified_at |
| `user_profiles` | 1:1 with users: name, photo object key, gender (optional), bio, avg rating cache |
| `refresh_tokens` | hashed refresh tokens, expiry, revoked_at *(added: needed for secure logout)* |
| `emergency_contacts` | per user |
| `driver_verifications` | driving licence document, status, reviewed_by, reviewed_at, reason |
| `vehicles` | owner, type, make/model, colour, registration_no (unique), seats, verification_status |
| `vehicle_documents` | RC / insurance files for a vehicle, status |
| `trips` | driver, vehicle, origin/destination points and addresses, route line, departure_at, seats_total, seats_available (CHECK ≥ 0), price_per_seat, status, preferences, version |
| `trip_stops` | ordered intermediate stops (point, address, sequence) |
| `bookings` | trip, passenger, seats, pickup/drop points, fare, status, partial unique index |
| `payments` | booking, razorpay order/payment ids (unique), amount, status, refund fields |
| `reviews` | booking, reviewer, reviewee, rating 1–5, unique (booking, reviewer) |
| `chat_messages` | booking (= conversation), sender, body, sent_at, read_at |
| `notifications` | user, type, title, body, data JSON, read_at |
| `device_tokens` | FCM tokens per user/device *(added: needed for push)* |
| `reports` | reporter, reported user / trip, reason, status, admin notes |
| `user_blocks` | blocker, blocked, unique pair |
| `sos_events` | user, trip, location, time, status *(added: SOS record)* |
| `audit_logs` | admin actions and key events, used for "platform activity" *(added)* |

All tables have `id` (UUID or bigint identity, decided in Phase 2), `created_at` and `updated_at`.
Money is stored as `NUMERIC(10,2)` in INR.

## 5. Local environment and ports

The existing dating stack is **not modified**. The carpooling app uses its own ports:

| Component | Carpooling | Dating (existing, untouched) |
|---|---|---|
| PostgreSQL | **shared server** `dating-postgres` :5432, database `carpooling_db`, role `carpool_app` | database `dating_app` |
| Backend | 8081 | 8080 |
| Admin (Angular dev) | 4300 | 4200 |
| Valkey | 6380 (own container `carpool-valkey`) | 6379 |
| MinIO | 9010 / 9011 (own container `carpool-minio`) | 9000 / 9001 |

Carpooling infrastructure will use its own Docker Compose project name (`carpooling-app`), so
`docker compose` commands in this folder can never affect `dating-*` containers.

## 6. Free vs paid services

| Service | Cost |
|---|---|
| PostgreSQL, PostGIS, Flyway, Spring, Flutter, Angular, Valkey, MinIO, Docker | Free / open source |
| OpenStreetMap tiles (`flutter_map`) | Free, but follow the OSM tile usage policy. Heavy production use needs your own tile server or a paid tile provider |
| OSRM routing | Free. The public demo server is for **development only**. For production, self-host OSRM (free, needs a server) |
| Nominatim geocoding | Free, limited to 1 request/second. For production, self-host it or use a paid geocoder |
| Google Maps / Routes / Places | **Paid** (requires a billing account; has a monthly free credit) |
| Firebase Phone Auth (OTP SMS) | **SMS is billed** per message on the Blaze plan. Check current Firebase pricing |
| Firebase Cloud Messaging | Free |
| Razorpay | Test mode is free. Live mode charges a per-transaction fee and requires KYC |
| Apple App Store / Google Play | Paid developer accounts are needed for publishing |

## 7. Branding
The app name, colours and logo live in one place per client: `mobile/lib/core/theme/brand_config.dart`
and `admin/src/styles/_brand.scss` (created in Phases 6 and 10). The backend reads `APP_NAME` from
its configuration.
