# DriVIND

*Empty Seats, Full Journeys.* · Shared Mobility

A complete carpooling platform. **Drivers** publish the trips they are already making and offer their
empty seats. **Passengers** search for a driver going their way, request a seat and share the travel
cost. An **admin dashboard** lets the platform team verify drivers, moderate users and watch activity.
A **women-only section** lets verified women offer and book rides with women only.

**Main features:** phone sign-up with OTP (and optional verified email login) · driver and vehicle
verification (two-/four-wheeler, fuel/electric, **vehicle photo with automatic number-plate check**) · offer rides with stops · route-based search (also by place name) · **ride requests**:
passengers post a need and drivers invite them · bookings without overbooking · real-time chat ·
notifications · payments by UPI/card through Razorpay · ratings · SOS and safety tools · women-only rides ·
spelling-tolerant place search · admin dashboard. A plain-language tour is in
[documentation/HOW_IT_WORKS.md](documentation/HOW_IT_WORKS.md).

> The brand name, logo, colours and font are set in a few files (see [Branding](#13-branding)).

| Part | What it is | Folder |
|---|---|---|
| **Mobile app** | The app drivers and passengers use (Android, iOS, and in a web browser for testing) | `mobile/` |
| **Backend API** | The server: business rules, data, security, real-time messages | `backend/` |
| **Admin dashboard** | A website for the platform team | `admin/` |
| **Infrastructure** | Docker setup for the database, cache and file storage, plus setup scripts | `infrastructure/` |
| **Documentation** | Product guide, architecture and security notes | `documentation/` |

**Other documents**
- [documentation/HOW_IT_WORKS.md](documentation/HOW_IT_WORKS.md): **start here**, a simple tour of every feature and how the app works (no technical knowledge needed)
- [documentation/PRODUCT_GUIDE.md](documentation/PRODUCT_GUIDE.md): every feature, what is pending, and **how to take the app live**
- [documentation/ARCHITECTURE.md](documentation/ARCHITECTURE.md): how the system is designed
- [documentation/SECURITY.md](documentation/SECURITY.md): security measures and production checklist

## Contents
1. [Technologies used and why](#1-technologies-used-and-why)
2. [How the pieces fit together](#2-how-the-pieces-fit-together)
3. [Project structure](#3-project-structure)
4. [What you need to install](#4-what-you-need-to-install)
5. [One-time setup](#5-one-time-setup)
6. [Run the applications (every time)](#6-run-the-applications-every-time)
7. [Test on a real Android phone](#7-test-on-a-real-android-phone)
8. [Try the whole flow](#8-try-the-whole-flow)
9. [Run the automated tests](#9-run-the-automated-tests)
10. [Configuration reference](#10-configuration-reference)
11. [Optional services: Firebase and Razorpay](#11-optional-services-firebase-and-razorpay)
12. [Troubleshooting](#12-troubleshooting)
13. [Branding](#13-branding)
14. [Stopping and cleaning up](#14-stopping-and-cleaning-up)

---

## 1. Technologies used and why

| Technology | What it does in this project | Why we chose it |
|---|---|---|
| **Flutter + Dart** | The mobile app | One codebase for Android, iOS and the browser |
| **Riverpod** | Holds app state such as the logged-in user | Simple, testable and widely used in Flutter |
| **go_router** | Moves between app screens | Sends logged-out users to the login screen automatically |
| **Dio** | Sends HTTP requests from the app | Refreshes an expired login automatically |
| **flutter_secure_storage** | Keeps login tokens on the phone | Uses the phone's secure keystore |
| **flutter_map + OpenStreetMap** | Maps in the app | Free and open, no API key or billing |
| **Google ML Kit text recognition** | Reads the number plate in a vehicle photo and checks it against the typed registration number | Free, runs on the phone (works offline, photo never leaves the device for this); Android and iOS only |
| **Inter + Outfit** | Fonts used in the app, dashboard, website and legal pages: Inter for text, Outfit for headings and buttons; the name DriVIND in slanted Exo 2 | Same look everywhere and very readable (includes ₹); bundled in the app so it works offline |
| **Java 21** | Language of the backend | Long-term-support version: stable, fast and widely known |
| **Spring Boot 4** | Backend framework | The standard for Java servers; security, database, validation and WebSocket built in |
| **Maven** | Builds the backend | Standard and simple for Spring Boot |
| **Spring Security + JWT** | Login, tokens, admin-only access | Proven security; JWTs suit mobile apps |
| **REST APIs** | How the apps talk to the server | Simple, works with any client, easy to test in Postman |
| **Spring WebSocket (STOMP)** | Live chat and live notifications | Messages arrive instantly |
| **PostgreSQL 17** | Main database | Reliable, free, and good at transactions (needed to book seats safely) |
| **PostGIS 3.5** | Location features in the database | Fast "near this route" searches, the heart of ride matching |
| **Flyway** | Creates and updates database tables | Every schema change is a versioned file, identical on every machine |
| **Valkey** | Fast in-memory store | Rate limits, one-time codes and caching; free (Redis-compatible) |
| **MinIO** | Stores photos and documents | Free, self-hosted, S3-compatible (moves easily to any cloud storage) |
| **OSRM** | Road routes, distance and driving time | Free, open-source routing on OpenStreetMap data |
| **Photon** + **Nominatim** | Place search (typo-tolerant, search-as-you-type) and "address of this point" | Free OpenStreetMap geocoding, no API key; Nominatim is the backup |
| **Firebase Cloud Messaging** (optional) | Push notifications | Free; the standard way to reach phones |
| **Firebase Phone Auth** (optional) | Real SMS one-time codes | Reliable SMS without writing an SMS integration (paid per SMS) |
| **Razorpay** (optional, test mode) | Online payments | Popular in India: UPI, cards, wallets; free test mode |
| **Angular 22 + TypeScript** | Admin dashboard | Well structured for business dashboards; TypeScript catches mistakes early |
| **Docker + Docker Compose** | Runs the database, cache and storage | Same setup on every computer with one command |
| **Testcontainers** | Backend tests | Tests use a real temporary PostGIS and Valkey |
| **Swagger / OpenAPI** | API documentation | Lists every endpoint in a browser; Postman imports it in one click |

---

## 2. How the pieces fit together

```
  Mobile app (Flutter) ──HTTP/JSON + WebSocket──▶ ┌─────────────────────────────┐
  (phone, emulator or browser)                    │  Backend API (Spring Boot)  │
  Admin dashboard (Angular) ──HTTP/JSON─────────▶ │  port 8081                  │
                                                  └──┬─────────┬─────────┬──────┘
                                                     │         │         │
                                PostgreSQL + PostGIS ┘   Valkey┘   MinIO ┘
                                (all data, routes)  (limits, codes) (photos, documents)

  External services used by the backend: OSRM (routes) · Photon + Nominatim (places) ·
  Razorpay (payments, optional) · Firebase (push notifications / SMS, optional)
```

---

## 3. Project structure

```
carpooling-app/
├── backend/                         Spring Boot API
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/carpooling/
│       │   ├── config/       settings, WebSocket, first-admin creation
│       │   ├── security/     login tokens, access rules, rate limiting
│       │   ├── exception/    one error format for the whole API
│       │   ├── validation/   phone numbers, passwords, file checks
│       │   ├── entity/       database tables as Java classes
│       │   ├── repository/   database queries (PostGIS queries in TripGeoRepository)
│       │   ├── dto/          request and response shapes
│       │   ├── mapper/       converts database data into responses
│       │   ├── service/      business rules (trips, bookings, payments...)
│       │   ├── integration/  MinIO, OSRM, Nominatim, Razorpay, Firebase clients
│       │   └── controller/   the API endpoints (admin endpoints in controller/admin)
│       └── resources/
│           ├── application.yml       all settings (read from environment variables)
│           └── db/migration/         Flyway database migrations
├── mobile/                          Flutter app
│   ├── assets/fonts/                Inter, Outfit, Exo 2 (with their open licences)
│   ├── web_dev_config.yaml          fixes the browser port to 5000
│   └── lib/
│       ├── core/        config, theme & branding, maps, API client, real-time, push
│       ├── data/        models and the API service
│       ├── features/    screens: auth, home, search, trips, bookings, chat, notifications,
│       │                profile, driver, location picker, safety, about
│       └── shared/      reusable widgets and formatting
├── admin/                           Angular dashboard
│   └── src/
│       ├── styles/_brand.scss       colours and design tokens
│       └── app/  core/ (API, login)  shared/ (badges, chart, dialogs)  pages/ (all screens)
├── infrastructure/
│   ├── docker-compose.yml           Valkey, MinIO and an optional PostgreSQL + PostGIS
│   ├── .env.example                 every setting, without secret values
│   ├── init-env.ps1                 creates .env with random secrets (Windows)
│   └── db/                          database setup scripts
└── documentation/                   product guide, architecture, security
```

---

## 4. What you need to install

| Tool | Version used | Needed for | Get it |
|---|---|---|---|
| Git | any recent | Getting the code | https://git-scm.com |
| Docker Desktop | 4.x (Compose v2+) | Database, Valkey, MinIO | https://www.docker.com/products/docker-desktop |
| Java JDK | **21** | Backend | https://adoptium.net (Temurin 21) |
| Maven | 3.9+ (optional) | Backend build | Not needed: the backend includes the Maven wrapper (`mvnw` / `mvnw.cmd`), which downloads Maven 3.9.11 the first time |
| Node.js | **22.22.3+, 24.15+ or 26+** (npm included) | Admin dashboard (Angular refuses older versions) | https://nodejs.org |
| Flutter SDK | 3.44+ (Dart 3.12+) | Mobile app | https://docs.flutter.dev/get-started/install |
| Google Chrome or Microsoft Edge | latest | Running the mobile app in a browser | already on most PCs |
| Android Studio | latest | Android emulator / building the APK | https://developer.android.com/studio |
| Xcode (macOS only) | latest | iOS builds (the app needs **iOS 15.5+**, required by ML Kit) | Mac App Store |

Check that everything is installed:
```powershell
git --version; docker --version; docker compose version; java -version; node -v; flutter --version
flutter doctor
```
You do **not** install PostgreSQL, Valkey or MinIO yourself (Docker runs them), and you do not need a
global Angular CLI (the dashboard has its own).

---

## 5. One-time setup

Commands are for **Windows PowerShell**. On macOS/Linux use the same commands in a terminal, except
where a note says otherwise.

### Step 1: Get the code
```powershell
git clone <repository-url> carpooling-app
cd carpooling-app
```

### Step 2: Create the settings file `infrastructure/.env`
It holds passwords and keys and is **ignored by Git**, so secrets are never committed.

**Windows:** creates the file and fills in random secrets:
```powershell
powershell -ExecutionPolicy Bypass -File .\infrastructure\init-env.ps1
```
**macOS/Linux:** copy the template and fill in the empty values (`openssl rand -hex 24` makes a good secret):
```bash
cp infrastructure/.env.example infrastructure/.env
# set: CARPOOL_DB_PASSWORD, CARPOOL_JWT_SECRET (32+ chars), CARPOOL_VALKEY_PASSWORD,
#      CARPOOL_MINIO_ROOT_USER, CARPOOL_MINIO_ROOT_PASSWORD, CARPOOL_ADMIN_PASSWORD (12+ chars)
```
`CARPOOL_ADMIN_PHONE` becomes the login of the first admin account (default `+919000000000`).

### Step 3: Start Docker Desktop
Open Docker Desktop and wait until it shows **Engine running**.

### Step 4: Database. Choose **one** option

**Option A (recommended for most people): a new database container.**
It runs PostgreSQL + PostGIS on port **5433**, so it never clashes with another database.
1. In `infrastructure/.env` set `CARPOOL_DB_PORT=5433` (and check `CARPOOL_DB_PASSWORD` has a value).
2. Start the database, Valkey and MinIO:
   ```powershell
   cd infrastructure
   docker compose --profile local-db up -d
   docker compose --profile local-db ps     # wait until postgres and valkey show "healthy"
   cd ..
   ```
   The container creates `carpooling_db`, the `carpool_app` user, PostGIS and the `carpool` schema
   automatically. **Skip Step 5.**

**Option B: you already run PostgreSQL 17 + PostGIS 3.5 in a Docker container.**
The script creates a **separate** database and user inside it. It never changes other databases,
never deletes anything, and is safe to run twice. Keep `CARPOOL_DB_PORT` at that container's port (usually 5432).
```powershell
powershell -ExecutionPolicy Bypass -File .\infrastructure\db\create-carpooling-db.ps1 -Container <your-postgres-container-name>
```
macOS/Linux:
`docker exec -i <container> sh -c 'psql -v carpool_pw=YOUR_DB_PASSWORD -U "$POSTGRES_USER" -d postgres' < infrastructure/db/01-create-carpooling-db.sql`

Either way, the **tables** are created automatically (Flyway) the first time the backend starts.

### Step 5: Start Valkey and MinIO (Option B only)
```powershell
cd infrastructure
docker compose up -d
docker compose ps
cd ..
```
Valkey runs on `localhost:6380`, MinIO on `localhost:9010` (web console: http://localhost:9011).

### Step 6: Install the app dependencies
```powershell
cd admin;  npm install;      cd ..
cd mobile; flutter pub get;  cd ..
```

---

## 6. Run the applications (every time)

1. Open **Docker Desktop** and wait for **Engine running** (the containers start by themselves).
   If they are not running: `cd infrastructure; docker compose up -d` (Option A: add `--profile local-db`).
2. Open **three terminals**:

**Terminal 1: Backend** (start first; wait for `Started CarpoolingApplication`)
```powershell
cd backend
.\mvnw.cmd spring-boot:run        # macOS/Linux: ./mvnw spring-boot:run  (or mvn spring-boot:run if Maven is installed)
```
`JAVA_HOME` must point to **JDK 21** (`java -version` alone is not enough: Maven uses `JAVA_HOME`).
| URL | What |
|---|---|
| http://localhost:8081/actuator/health | Should show `{"status":"UP"}` |
| http://localhost:8081/swagger-ui.html | Every API endpoint, testable in the browser |
| http://localhost:8081/v3/api-docs | For **Postman**: Import → Link → paste this URL |

**Terminal 2: Admin dashboard** → http://localhost:4300
```powershell
cd admin
npm start
```
(If Angular asks to share usage data, type `n` and press Enter.)

**Terminal 3: Mobile app**
```powershell
cd mobile
flutter run
```
Flutter shows a numbered list of devices, for example `[1]: Chrome  [2]: Edge  [3]: emulator-5554`.
Type the number:
- **Chrome / Edge:** opens at http://localhost:5000 (the port is fixed by `mobile/web_dev_config.yaml`
  and allowed by the backend). In a browser, online payment and push notifications are not
  available; everything else works.
- **Android emulator:** start one first (Android Studio → Device Manager → ▶). It reaches your
  computer's backend at `http://10.0.2.2:8081` automatically.

Keys in the `flutter run` window: **`R`** restart the app · **`r`** quick reload · **`q`** quit.

### Logging in

There are three kinds of login: the **admin** (platform team), **app users** (drivers and passengers)
and **developers** calling the API directly. Nothing below is a real secret for production: in local
development no SMS or email is sent, and codes are printed in the backend window instead.

#### Admin: dashboard at http://localhost:4300

| Field | Value |
|---|---|
| Mobile number | `CARPOOL_ADMIN_PHONE` in `infrastructure/.env` (default **`+919000000000`**) |
| Password | `CARPOOL_ADMIN_PASSWORD` in `infrastructure/.env` (random, made by `init-env.ps1`) |

See your values:
```powershell
Select-String -Path .\infrastructure\.env -Pattern "CARPOOL_ADMIN_"
```
- The admin account is created automatically the **first time the backend starts** (the password must
  be 12+ characters). Changing the password in `.env` later does **not** change the existing account. To
  reset it, open the mobile app → *Log in* → **Forgot password?** with the admin number (the code is in
  Terminal 1), or reset the database (section 14).
- Use the admin number only for the dashboard; sign up separate numbers for app testing.
- 8 wrong passwords lock that number for 15 minutes.
- The real password is never written in this README: `.env` is ignored by Git, and each machine has its own.

#### App users: mobile app at http://localhost:5000 (or the phone app)

There are no ready-made user accounts: **sign up** once, then log in with the phone number and password.

1. Welcome screen → *Next* → **Create an account**.
2. Enter any 10-digit number starting with 6–9 (it doesn't need to be a real phone), e.g. `9000000201`.
3. Tap **Send code**. No SMS is sent while `CARPOOL_OTP_PROVIDER=dev`; the code is printed in Terminal 1:
   ```powershell
   # if the backend's output goes to a file instead, e.g. backend
un.log:
   Select-String -Path .\backend\run.log -Pattern "DEV OTP" | Select-Object -Last 1
   ```
   `[DEV OTP] REGISTER code for +91******0201 is 477123 (valid 5 min)`. Use the **newest** code; each
   *Send code* makes a new one, and the example codes in this README never work.
4. Enter the code, your name and a password (8+ characters with letters and a number) → done.
5. Next time: **Log in** with `9000000201` (with or without `+91`) and that password.
   Forgot it? *Forgot password?* sends a reset code the same way.

| Suggested test account | Use it as | At sign-up |
|---|---|---|
| `9000000201` | Driver (woman) | Gender **Female** |
| `9000000202` | Passenger (woman) | Gender **Female** |
| `9000000203` | Passenger / driver (man) | Gender **Male** |

Use a normal window for one account and an **incognito/InPrivate** window for another: each window keeps
its own login. **Email codes** (verify email, log in by email) work the same way: look for `[DEV EMAIL]`.

To make an account a driver: Profile → *Driving licence* → submit, and *My vehicles* → add a vehicle
with its photo and RC; then approve both in the admin dashboard (section 8).

#### Developers: the API (Swagger, Postman, curl)

The API is at http://localhost:8081. Most endpoints need a **Bearer token**, which you get by logging in
as any user (or the admin, for `/api/v1/admin/**`).

**Swagger UI** (http://localhost:8081/swagger-ui.html):
1. Open **POST /api/v1/auth/login** → *Try it out* → body
   `{"phone": "+919000000201", "password": "your-password"}` → *Execute*.
2. Copy `accessToken` from the response.
3. Click **Authorize** (top right) → paste the token → *Authorize*. All requests now send it.

**curl / PowerShell:**
```powershell
$login = Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/v1/auth/login `
  -ContentType 'application/json' -Body '{"phone":"+919000000201","password":"your-password"}'
$h = @{ Authorization = "Bearer $($login.accessToken)" }
(Invoke-RestMethod -Uri http://localhost:8081/api/v1/vehicles -Headers $h) | Format-Table   # e.g. my vehicles
```
**Postman:** Import → Link → `http://localhost:8081/v3/api-docs`, then set *Authorization → Bearer Token*.

- Access tokens last **15 minutes**; get a new one with **POST /api/v1/auth/refresh**
  (`{"refreshToken": "..."}`) or simply log in again.
- New user accounts are created with **POST /api/v1/auth/otp/send** (`{"phone": "...", "purpose": "REGISTER"}`)
  then **POST /api/v1/auth/register** with the code from Terminal 1.
- Database access (read-only checks): `docker exec -it carpool-postgres psql -U carpool_app -d carpooling_db`
  (tables are in the `carpool` schema; password `CARPOOL_DB_PASSWORD` in `.env`).
- MinIO (uploaded photos and documents): http://localhost:9011, login `CARPOOL_MINIO_ROOT_USER` /
  `CARPOOL_MINIO_ROOT_PASSWORD` from `.env`.

---

## 7. Test on a real Android phone

The phone must reach the backend running on your computer.

1. **Same network:** connect the phone and the computer to the same Wi-Fi (or the computer to the
   phone's hotspot). Find the computer's address with `ipconfig` (e.g. `192.168.1.20`).
2. **Allow the phone in** (once; PowerShell **as Administrator**):
   ```powershell
   Set-NetConnectionProfile -InterfaceAlias "Wi-Fi" -NetworkCategory Private
   New-NetFirewallRule -DisplayName "Carpooling backend 8081" -Direction Inbound -Protocol TCP -LocalPort 8081 -Action Allow -Profile Private
   ```
   Check from the phone's browser: `http://<computer-IP>:8081/actuator/health` → `{"status":"UP"}`.
   You can also check `http://<computer-IP>:8081/api/v1/app/config`, which shows the app's settings as text.
3. **Build the APK** with your computer's address. **Always** add `--dart-define=API_BASE_URL=...`;
   without it the APK looks for the Android emulator's address and shows *"Can't reach the server"* on a real phone:
   ```powershell
   cd mobile
   flutter build apk --release --dart-define=API_BASE_URL=http://<computer-IP>:8081
   ```
   Output: `mobile/build/app/outputs/flutter-apk/app-release.apk` (a few minutes the first time).
   Open the folder with `explorer build\app\outputs\flutter-apk`.
4. **Install:** send the APK to the phone (Drive, WhatsApp, USB copy), open it and allow
   "Install unknown apps" (uninstall an older copy first if asked), **or** with USB debugging on: `flutter install`.
   For live testing with hot reload over USB: `flutter run --dart-define=API_BASE_URL=http://<computer-IP>:8081`.

**Plain `http://` on a release APK:** Android normally blocks it. The build allows it automatically
**only** when `API_BASE_URL` starts with `http://` (a test server on your network); an `https://`
production build keeps it blocked. To go live with `https://`, see
[PRODUCT_GUIDE.md → Going live](documentation/PRODUCT_GUIDE.md#5-how-to-make-the-app-live).

**If it can't connect:**
| Check | Fix |
|---|---|
| The phone's browser can't open the link in step 2 | Add the firewall rule (step 2); use the same Wi-Fi |
| College or office Wi-Fi | These often block device-to-device traffic. Put the computer on the **phone's hotspot** |
| The computer's IP changed (new Wi-Fi, restart) | Run `ipconfig` again and **rebuild** the APK with the new address |
| Location looks wrong while testing on the computer | Normal: computers have no GPS. On the phone, turn GPS on |

---

## 8. Try the whole flow

Use two accounts at once: a **driver** in a normal browser window and a **passenger** in an
**incognito/InPrivate** window (each window keeps its own login), plus the admin dashboard in a tab.

1. **Sign up both accounts** (codes from Terminal 1).
2. **Driver:** Profile → *Driving licence* → number, expiry date and any photo → *Submit*.
3. **Driver:** Profile → *My vehicles* → *Add vehicle* → choose **Four-wheeler** or **Two-wheeler**, **Fuel** or
   **Electric**, fill in the details and **add a photo of the vehicle with its number plate** → *Save vehicle*.
   Then *Upload document* → **Registration certificate (RC)**. (See *Vehicle photo and number-plate check* below.)
4. **Admin:** *Driver verification* → **Approve**; *Vehicle verification* → compare the photo's number plate with
   the registration number (the plate-check result is shown under the photo) → **Approve**.
5. **Driver:** *Offer a ride* → start, optional stops, destination, time (1–2 hours ahead), seats, price → **Publish**.
6. **Passenger:** *Find* → same start/destination (or points along the route), **the trip's date** → *Search rides* → open the trip → **Request a seat**.
7. **Driver:** the request arrives live → open the trip → *Seat requests & passengers* → **Accept**.
8. **Chat** from the booking or trip screen; messages appear instantly in the other window.
9. **Driver:** *Start trip* (allowed from 2 hours before departure) → *Complete trip*.
10. **Both:** open the booking → **Rate**. Check the admin dashboard for statistics and activity.

### Vehicle photo and number-plate check

Every vehicle needs a photo showing its **number plate**, and the plate must match the registration
number the driver typed.

| Where | What happens |
|---|---|
| **Android / iOS app** | After *Take photo* or *Choose from gallery*, **Google ML Kit** reads the plate on the phone. The app shows **"Number plate matches KA01AB1234"** (green) or a red message, and **Save is blocked until they match**. Spaces, dashes, the "IND" mark and common misreads (O/0, I/1, S/5, B/8, Z/2, G/6) are tolerated |
| **Browser (testing)** | ML Kit cannot run in a browser, so there is no automatic check: the app says the plate will be checked by the team |
| **Backend** | Compares what the app read with the registration number itself (it doesn't trust the app's answer) and stores **MATCHED**, **MISMATCH** or **NOT_CHECKED** with the photo. Editing the registration number re-checks it and asks for a new photo |
| **Admin dashboard** | *Vehicle verification* shows the photo next to the number, with **✓ Plate matched**, **✗ Plate does not match** or **Not auto-checked**. A vehicle can't be approved without an RC document **and** a photo |

Vehicles also record **Two-wheeler / Four-wheeler** (four-wheelers then pick a body type) and
**Fuel** (petrol, diesel, CNG) or **Electric**. Vehicles added before this change count as Fuel and need a
photo before they can be approved.

To try the automatic check you need the app on a real phone or emulator (section 7); in the browser only
the admin check applies.

### Try the women-only section

Women can travel only with women inside the same app: a **Women only** tab on *Find*, and women
drivers can **accept only female passengers**. Only women whose ID an admin approved can see, offer
or book these rides. The full explanation is in
[PRODUCT_GUIDE.md → Women-only section](documentation/PRODUCT_GUIDE.md#3-women-only-section-how-it-works).

Use **three** accounts: a woman driver (normal window), a woman passenger (incognito window), and a
man (another browser) to check that he can't see the ride.

1. **Both women:** choose Gender **Female** when signing up (existing accounts: Profile → *Edit profile* →
   Gender **Female** → Save).
2. **Both women:** Profile → **Women-only rides** → choose any photo as the ID → *Submit for verification*
   (status: *ID under review*).
3. **Admin:** left menu **Women verification** → *View ID* → **Approve** both. Each woman gets a notification.
4. **Woman driver** (already a verified driver with a verified vehicle, steps 2–4 above):
   Profile → **Women-only rides** → turn on **Accept only female passengers**.
5. **Woman driver:** *Offer a ride* → publish. The ride shows the pink **♀ Women only** badge.
6. **Woman passenger:** *Find* → switch to **Women only** → search the same route and date → the ride
   appears → **Request a seat**.
7. **Man:** search the same route. The ride is **not** shown, and he has no *Women only* tab.

Checks you can also try: an unverified woman sees a 🔒 on the *Women only* tab; a verified woman
cannot change her gender in *Edit profile*; rejecting with a reason shows that reason in her profile.

### Try ride requests (drivers invite passengers)

Passengers can post what they need, and drivers going that way invite them. Use the driver and
passenger accounts from above.

1. **Passenger:** *Find* → yellow card **Can't find a ride? → Post** (or *Post a ride request* on an empty
   search) → from, to, date, **From** time and how flexible (30 min to 3 h), seats → **Post ride request**.
2. **Driver:** *Offer a ride* on the same route, departing inside that window (for points in the middle of
   the route, the app estimates when the driver passes there). Publish.
   → The passenger gets **"A ride matches your request"**.
3. **Driver:** open the trip → *Manage trip* → **People going your way** → the passenger appears with first
   name, rating and the **area** only (no exact address) → **Invite** (optional message).
4. **Passenger:** notification **"A driver can take you"** → *My ride requests* → **Accept** (seat booked
   straight away) or **Decline**. The driver is notified either way.

Posting the request after the ride exists also works: the request card shows
**"1 ride already going your way"**.

### Try repeat rides, saved routes and live sharing

1. **Saved route (passenger):** Find → yellow card → **Daily routes** (or Profile → *Saved routes*) → **Save a route**:
   from, to, days (e.g. Mon–Fri), leave from 8:00, flexible 1 h, auto request on. Turn on **I also travel back**
   and pick 6:00 PM: the evening return (destination → start) is saved too, shown as one *Commute* card.
2. **Repeat ride (driver):** *Offer a ride* on the same route, departing inside that window → turn on **Repeat this
   ride** → days and weeks → **Publish**. Each day for the next week appears in My trips → *As driver*, and the
   repeat ride is listed under **Repeating rides** (with **Stop**).
   → The passenger gets **"Seat requested for you"**, and the driver gets the usual seat request to accept.
3. **Live sharing:** on a confirmed ride, open the trip → **Share live trip with family** → *Send on WhatsApp* or
   *Copy link*. Open the link in a browser: it shows the ride. The driver taps **Start trip** and keeps the trip
   screen open; the car's dot then moves on the passenger's map and on the shared page about every 10 seconds.

On your Wi-Fi the share link uses the computer's address, so it opens only on the same network until the server is online.

### Try driver plans (free rides, subscription, payouts)

Drivers keep 100% for their first 25 completed rides, then pay 10% commission on in-app payments unless they
have a prepaid plan (₹99/month, ₹999/year). Passengers never pay a plan.

1. Driver: Profile → **Earnings & plan**. It shows free rides left, the plans, and **Add your UPI ID** (save e.g. `test@okaxis`).
2. Admin portal → **Plans & payouts → Settings**: set *Free rides* to `1` to see the commission quickly.
3. Complete two rides where the passenger **paid in the app**: the first is *Free ride · 100%*, the second shows *10% commission*.
4. Admin → a driver's page → **Give free subscription** (e.g. 30 days): the driver's screen shows **Subscribed**.
   This is the way to test plans without Razorpay keys; **Subscribe** in the app needs Razorpay test keys.
5. Admin → **Plans & payouts → Payouts due**: type a UPI reference → **Mark paid**. The driver is notified.
6. Set the settings back (25, 10%, ₹99, ₹999) when done.

### Try bike pooling

1. Rider: Profile → **My vehicles** → Add → **Two-wheeler** (one passenger seat), Fuel or Electric, with a photo of the number plate.
2. Rider: Profile → **Driver verification** → on the *Bike / scooter rides* row tap **Add** (or choose *Bike* / *Both* when uploading the licence).
3. Admin portal → **Driver verification** → Pending → **Approve bike**; **Vehicle verification** → approve the bike.
4. Rider: **Offer a ride** → pick the bike (seats fixed at 1), tick **I carry a spare helmet**, keep it under 60 km and about ₹3/km → Publish.
5. Passenger: **Find** → results → tap **Bike** (and **Spare helmet**) → request a seat.
6. Rider accepts. Passenger opens the booking: **Plate matches** and a **4-digit pickup code**.
7. Rider taps **Start ride** and enters the code. A wrong code is refused.
8. A rider with only a bike sees the **₹49/month · ₹499/year** bike plan in *Earnings & plan*.

### Try refer friends

1. User A: Profile → **Refer friends** → note the 6-letter code.
2. Sign up user B with that code in **Friend's referral code (optional)**. A gets "A friend joined with your code".
3. A (as driver) gives B a ride and completes it. Both get **10 extra free rides**; A's *Earnings & plan* shows 35 free rides.
4. A user without a code can add one later in *Refer friends → Have a friend's code?* until their first completed ride.

### Try email verification and email login

1. Add an email at sign-up, or in Profile → *Edit profile*. Profile shows it as **Not verified**.
2. Profile → tap the email row → **Send code** → copy the `[DEV EMAIL]` code from Terminal 1 → **Verify**.
3. Log out. On the log-in screen type the **email** (instead of the phone number) and the password.
4. *Forgot password* also accepts the verified email.

Changing the email makes it **Not verified** again. An unverified email can't be used to log in.

### Try map search

| Type | Expect |
|---|---|
| `banglore` (misspelt) | Bengaluru, then its main places: Majestic, KSR Station, Airport, Electronic City… |
| `vaniyambadi bus stop` (or *bus stand*, *busstand*) | **Vaniyambadi Bus Station** first |
| `banglore electronic` | Electronic City |
| A shop not on the map, with a town (`ahamadiya hotel vaniyambadi`) | The town, with "This place isn't on the map yet": tap it and move the pin |
| Vaniyambadi → Bengaluru on the wrong date | "No rides on that date" plus the same route on **other days** |

---

## 9. Run the automated tests

```powershell
cd backend;   .\mvnw.cmd test                   # 45 tests (needs Docker running)
cd ..\mobile; flutter analyze; flutter test     # static checks + 19 tests
cd ..\admin;  npx ng test --watch=false         # 4 tests
```
Backend tests start **temporary** PostGIS and Valkey containers on random ports and remove them
afterwards; they never touch your real database. They cover sign-up with OTP, login, token
rotation and theft detection, admin-only access, suspension, PostGIS route matching (including
direction), the booking lifecycle, duplicate requests, **4 simultaneous accepts for the last seat**,
cancellations, blocking, chat privacy, SOS, reviews, payment signatures, upload checks and the
women-only rules (only admin-verified women can see, offer or book women-only rides), two-way
matching (ride requests, invites, alerts and the 3-hour window), search by place name, automatic
closing of never-started rides, email verification and email login, and place-search spelling,
bus-stop wording and town matching, driver plans (free rides, commission, subscription, payouts), refer friends and bike pooling (two-wheeler approval, bike rules, filters, pickup code, plate check, bike plan),
and the vehicle-photo number-plate matching (spacing, the IND mark and OCR look-alike characters).

---

## 10. Configuration reference

All settings are environment variables, kept in `infrastructure/.env` for local development
(template: `infrastructure/.env.example`). The backend reads this file automatically; on a server,
set real environment variables instead.

| Variable | What it does |
|---|---|
| `CARPOOL_DB_HOST`, `CARPOOL_DB_PORT`, `CARPOOL_DB_NAME`, `CARPOOL_DB_USER`, `CARPOOL_DB_PASSWORD` | Database connection |
| `CARPOOL_LOCAL_DB_PORT` | Port of the optional database container (default 5433) |
| `CARPOOL_SERVER_PORT` | Backend port (default 8081) |
| `CARPOOL_JWT_SECRET` | Signs login tokens (32+ characters). Changing it logs everyone out |
| `CARPOOL_CORS_ORIGINS` | Browser addresses allowed to call the API (default `http://localhost:4300,http://localhost:5000`) |
| `CARPOOL_ADMIN_PHONE`, `CARPOOL_ADMIN_PASSWORD` | First admin account (created only while no admin exists) |
| `CARPOOL_OTP_PROVIDER` | `dev` (codes in the backend log, development only) or `firebase` (real SMS) |
| `CARPOOL_OTP_DAILY_SMS_LIMIT` | Most codes sent per day for the whole app (default 300). Also: 1 per minute, 5 per hour and 10 per day for one number, 20 per hour from one network address |
| `CARPOOL_EMAIL_PROVIDER` | `dev` (email codes in the backend log). The only option until an email service (SMTP) is chosen |
| `CARPOOL_TRIP_AUTO_CLOSE_HOURS` | Hours after departure before a never-started ride is closed automatically (default 6) |
| `FIREBASE_PROJECT_ID` | Your Firebase project ID (for `firebase` OTP) |
| `FCM_SERVICE_ACCOUNT_FILE` | Path to a Firebase service-account key kept **outside** the project; turns on push |
| `CARPOOL_VALKEY_HOST`, `CARPOOL_VALKEY_PORT`, `CARPOOL_VALKEY_PASSWORD` | Valkey connection |
| `CARPOOL_MINIO_*` | MinIO ports, user, password and bucket |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Razorpay **test** keys |
| `RAZORPAY_ALLOW_LIVE` | Must be `true` before live keys work (keep `false`) |
| `OSRM_BASE_URL`, `PHOTON_BASE_URL`, `NOMINATIM_BASE_URL` | Routing and place-search servers |
| `CARPOOL_REQUIRE_VERIFIED_DRIVER` | `true` (default): admin approval needed before publishing trips |
| `CARPOOL_API_DOCS_ENABLED` | Swagger on/off (set `false` in production) |

Mobile app build settings (passed to `flutter run` / `flutter build`):
| Setting | Default | Use |
|---|---|---|
| `--dart-define=API_BASE_URL=...` | browser: `http://localhost:8081` · Android emulator: `http://10.0.2.2:8081` | Backend address (real phone, server) |

Business rules (refund percentages, search radius, reminder time, rate limits) are in
`backend/src/main/resources/application.yml` under `app:`.

---

## 11. Optional services: Firebase and Razorpay

The app runs fully without these.

### Firebase: push notifications (and later, real SMS codes)
1. Create a project at https://console.firebase.google.com (the free Spark plan is enough for push).
2. Add an **Android app** with package name `com.carpooling.carpooling_app` and download
   `google-services.json` into `mobile/android/app/`. (iOS: add an iOS app and put
   `GoogleService-Info.plist` in `mobile/ios/Runner/`.) Both files are git-ignored.
   Without this file the Android app still builds, just without push notifications.
3. **Backend push:** Project settings → Service accounts → *Generate new private key*. Save the file
   **outside** the project (e.g. `C:\Users\<you>\secrets\`) and set `FCM_SERVICE_ACCOUNT_FILE` to its path.
4. **Real SMS codes (optional, paid per SMS on the Blaze plan):** Authentication → Sign-in method →
   enable **Phone**; set `CARPOOL_OTP_PROVIDER=firebase` and `FIREBASE_PROJECT_ID`.
5. Restart the backend. The log shows `FCM push notifications enabled for project ...`.
6. **Protect the SMS bill** (with real SMS codes):
   - Authentication → Settings → **SMS region policy** → *Allow* → only **India**.
   - Project settings → your Android app → add the **SHA-1 and SHA-256** fingerprints
     (`cd mobile/android; .\gradlew.bat signingReport`), and later the Play App Signing ones from Play Console.
   - **App Check** (built into the app): Firebase console → App Check → register the Android app with
     **Play Integrity**. APKs installed outside Google Play need a debug token: App Check → Apps → ⋮ →
     *Manage debug tokens* → add one, then build with `--dart-define=APP_CHECK_DEBUG_TOKEN=<token>`.
     Never use a debug token in the Play Store build. Once the App Check page shows mostly
     *verified* requests, turn on **Enforce** for Authentication.
   - The backend also limits codes per number, per network address and per day (`CARPOOL_OTP_DAILY_SMS_LIMIT`).

### Razorpay test payments
1. Create an account at https://razorpay.com → **Test mode** → Settings → API Keys → *Generate Test Key*.
2. Set `RAZORPAY_KEY_ID=rzp_test_...` and `RAZORPAY_KEY_SECRET=...` in `.env`; restart the backend.
3. Webhook (when the backend is online): `https://<your-domain>/api/v1/webhooks/razorpay` with events
   `payment.captured`, `payment.failed`, `refund.processed`; put its secret in `RAZORPAY_WEBHOOK_SECRET`.
4. Rebuild and install the APK, book a seat, let the driver accept, then tap **Pay**. Razorpay's screen
   offers **UPI** (GPay, PhonePe, Paytm, UPI ID, QR), cards, net banking and wallets.
   - UPI test IDs: **`success@razorpay`** (payment succeeds) and **`failure@razorpay`** (payment fails).
   - The booking shows **Paid** only after the backend checks Razorpay's signature.
   - Payments work in the Android/iOS app, not in the browser. No real money moves with test keys.

> Status: payment code is built, and the signature checks have automated tests. A real test payment
> needs your Razorpay test keys first (they are empty by default).

---

## 12. Troubleshooting

| Problem | Fix |
|---|---|
| Backend: `CARPOOL_JWT_SECRET must be set` | Do setup Step 2 (32+ characters) |
| Backend: `PostGIS extension is missing` | The database was not prepared: setup Step 4 |
| Backend: `Connection refused` to 5432/5433 | Database container not running, or wrong `CARPOOL_DB_PORT` |
| Backend: Valkey `NOAUTH` / connection errors | `cd infrastructure; docker compose up -d`; check `CARPOOL_VALKEY_PASSWORD` |
| App in browser: "Cannot reach the server" or a spinner that never stops | Backend not running, or not restarted after changing `.env`. The app must run on port **5000** |
| Admin: "Cannot reach the server" | Backend not running, or `http://localhost:4300` missing from `CARPOOL_CORS_ORIGINS` |
| Admin login fails | Use `CARPOOL_ADMIN_PHONE` / `CARPOOL_ADMIN_PASSWORD` from `.env` (copy-paste the password). 8 wrong tries lock that number for 15 minutes. Changed the password in `.env` after the first start? See *Logging in* (section 6) |
| `flutter run`: "No supported devices" | Open Chrome/Edge (web support is included) or start an Android emulator |
| Phone: "Can't reach the server" | APK built **without** `--dart-define=API_BASE_URL=http://<computer-IP>:8081`, wrong or changed IP (check `ipconfig`), firewall rule missing (section 7), not on the same Wi-Fi, or backend not running |
| Phone: works in the phone's browser but not the app | Rebuild the APK with the current IP and reinstall it |
| "Code is incorrect" when signing up | Use the **newest** `[DEV OTP]` code from Terminal 1 (not the example codes in this README); codes expire after 5 minutes |
| Driver cannot publish / "Publish" greyed out | Licence **and** vehicle must be approved in the admin dashboard; the vehicle needs an RC document **and** a photo with the number plate |
| Add vehicle: "The number plate in the photo does not match" | Check the typed registration number; retake the photo closer, in good light, with the whole plate in view |
| Admin: "A vehicle photo showing the number plate must be uploaded" | The owner hasn't added a photo: My vehicles → **Edit** → add the photo |
| Mobile app in the browser shows a **blank white page** | A debug build from `flutter run` only works in the Chrome window Flutter opens. To use any browser tab, build it (`cd mobile; flutter build web`) and serve `mobile/build/web` on port 5000, or open the app from the window `flutter run` started |
| Maven: `PKIX path building failed` / `unable to find valid certification path` | Antivirus or a company network is inspecting HTTPS. Tell Java to use the Windows certificate store: set `MAVEN_OPTS=-Djavax.net.ssl.trustStoreType=Windows-ROOT` |
| `ng serve`: "requires a minimum Node.js version" | Update Node.js (section 4) |
| Backend fails to build: wrong Java version | Set `JAVA_HOME` to JDK 21 and open a new terminal |
| Search finds nothing | Pick the trip's **date** (a ride at 12:30 AM belongs to the **next** day; the app then lists rides on other days); the trip must be published and in the future; widen "Pickup within" |
| A ride still shows "Not started" / stays upcoming | The driver didn't tap **Start trip**. It is closed automatically 6 hours after departure |
| Can't offer more seats | Limited to the vehicle's seats minus the driver. Fix the seat count in **My vehicles** (the vehicle is re-checked by the admin) |
| Map pin is in the wrong town | Laptops/desktops have no GPS and guess from the internet connection. Drag the map to the spot; on a phone turn GPS on |
| A shop or hotel isn't found in place search | Free map data (OpenStreetMap) misses many small places. Search the town, then move the pin. Main pickup points can be added to `backend/src/main/resources/popular-places.json` |
| Women only cards not visible | The account's gender isn't Female (Profile → Edit profile), or the app needs a refresh. Men never see them |
| Log in with email: "isn't verified yet" | Log in with the phone number, then Profile → Email → **Verify** (code in Terminal 1) |
| Pay button shows an error | Razorpay test keys are not set (section 11), or you are in the browser (payments need the phone app) |
| Port 8081 / 4300 / 5000 already in use | Stop the other program, or change `CARPOOL_SERVER_PORT` / `admin/angular.json` / `mobile/web_dev_config.yaml` (and update `CARPOOL_CORS_ORIGINS`) |
| Backend tests fail to start | Docker Desktop must be running |
| Docker Desktop install: "Virtual Machine Platform" is not enabled | Run `wsl --install` in an administrator PowerShell and restart, or choose **All-users installation** in the Docker installer |

---

## 13. Branding

The brand and app name is **DriVIND** ("Drive" + IND for India) everywhere (app, admin console, © lines). Category: **Shared Mobility**.
Tagline *Empty Seats, Full Journeys.* Fresh, calm and modern: teal `#0F766E` (primary), saffron `#F59E0B`
(accent, and the "IND" (India) of the wordmark), classic maroon `#800000` for the "V" of the wordmark
(three colours: Dri teal, V maroon, IND saffron; in dark mode the V uses the lighter `#F28B82` so it can be read), soft mint-white page background `#F4FAF9` with white
cards and borders `#DCE8E6`, Inter and Outfit fonts. The tagline shows next to the logo on the welcome, log-in and
sign-up screens.

| What | File |
|---|---|
| Logo source (a road drawn as the letter D, with saffron edges and white lane dashes, on a teal tile, with a bold saffron V inside: D + V) | `branding/logo.svg`, rendered to `branding/logo.png` |
| App name, tagline, colours, font (mobile) | `mobile/lib/core/theme/brand_config.dart` |
| Shapes, buttons, inputs, cards (mobile) | `mobile/lib/core/theme/app_theme.dart` |
| Colours and design tokens (admin, light + dark) | `admin/src/styles/_brand.scss` |
| Admin name and API address | `admin/src/app/core/config.ts` |
| Android app label | `mobile/android/app/src/main/AndroidManifest.xml` (`android:label`) |
| iOS app name | `mobile/ios/Runner/Info.plist` (`CFBundleDisplayName`) |
| Backend name | `APP_NAME` environment variable |

---

## 14. Stopping and cleaning up

Stop the apps with **Ctrl + C** in each terminal. Then:
```powershell
cd infrastructure
docker compose stop                       # stops Valkey and MinIO
docker compose --profile local-db stop    # Option A: also stops the database
```
Deleting data is **permanent**; only do it if you are sure:
```powershell
docker compose --profile local-db down -v   # Option A: removes the containers AND their data
```
Option B (separate database in your own container):
```powershell
docker exec -i <container> sh -c 'psql -U "$POSTGRES_USER" -d postgres -c "DROP DATABASE carpooling_db;" -c "DROP ROLE carpool_app;"'
```
