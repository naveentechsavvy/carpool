# Carpooling App: Product Guide

What the app does today, what is still pending, and how to take it live for real users.

> **New to the app?** Read [HOW_IT_WORKS.md](HOW_IT_WORKS.md) first: a simple, non-technical tour of every feature.
> For installing and running the code on your own computer, see the [README](../README.md).

## Contents
1. [What the app is](#1-what-the-app-is)
2. [Features (done)](#2-features-done)
3. [Women-only section: how it works](#3-women-only-section-how-it-works)
4. [Pending work](#4-pending-work)
5. [How to make the app live](#5-how-to-make-the-app-live)
6. [Estimated running costs](#6-estimated-running-costs)
7. [Launch checklist](#7-launch-checklist)

---

## 1. What the app is

A carpooling platform with three parts:

| Part | Who uses it | Status |
|---|---|---|
| **Mobile app** (Android, iOS, browser) | Drivers and passengers | Built and tested on Android and in the browser; iOS not yet built (needs a Mac) |
| **Backend server** | Powers both apps | Built and tested (35 automated tests + a 29-step end-to-end check) |
| **Admin dashboard** (website) | The platform team | Built and tested |

**How it works, in short:** a driver who is already making a trip publishes it with free seats and a
price per seat. A passenger searches for a ride going their way and requests a seat, **or** posts a ride request
and drivers going that way invite them. They chat to agree on the pickup, travel together, and rate
each other afterwards.

---

## 2. Features (done)

✅ = working now · 🔑 = built, works once you add your own account keys (Firebase / Razorpay)

### Accounts and profile
- ✅ Sign up with mobile number + one-time code (OTP), name, **gender** (Female / Male / Other), optional email, password
- ✅ Log in / log out; stays signed in securely (automatic token refresh)
- ✅ Forgot password with a one-time code, by SMS or by verified email
- ✅ **Email verification:** an added email is confirmed with a 6-digit code (Profile → Email → Verify); once
  verified, the user can **log in with phone number OR email**. Changing the email makes it unverified again.
  Codes are written to the backend log as `[DEV EMAIL]` until an email service (SMTP) is chosen
- ✅ Profile: photo, name, email, gender, date of birth, bio, rating, "member since"
- ✅ Change password (logs out other devices) and deactivate account (log in again to reactivate)
- ✅ One account can be both a **driver** and a **passenger**
- 🔑 Real SMS codes through Firebase (today codes appear in the server log for testing)

### For drivers
- ✅ **Register as a driver:** upload a driving-licence photo with number and expiry date
- ✅ **Vehicles:** **two-wheeler or four-wheeler** (four-wheelers pick a body type), **fuel or electric**, make,
  model, colour, year, registration number, seats; upload documents (registration certificate, insurance,
  pollution certificate)
- ✅ **Vehicle photo with number plate (required):** on Android/iOS, Google ML Kit reads the plate on the phone
  and **Save is blocked unless it matches** the typed registration number (spacing, the IND mark and look-alike
  characters such as O/0 and B/8 are tolerated). The backend re-checks what the app read and stores
  *matched / does not match / not checked*; in the browser there is no automatic check. Changing the
  registration number asks for a new photo
- ✅ Seats offered are limited to the vehicle's seats minus the driver, with an explanation and a **Fix** link
  when the limit is reached
- ✅ Publishing trips is allowed only after an admin approves the licence **and** a vehicle
  (nothing is shown as "verified" before that)
- ✅ **Offer a ride:** start, destination, up to 5 stops, date/time, seats, price per seat, notes,
  preferences (smoking, pets, music, luggage, women-only)
- ✅ Save as draft or publish; edit (route, time and price lock once someone has booked); cancel
- ✅ See seat requests, **accept / decline**, see confirmed passengers, cancel a booking
- ✅ **Start** and **complete** a trip; full trip history

### For passengers
- ✅ **Search rides** by pickup, destination, date and seats, with adjustable pickup distance (1–20 km)
- ✅ **Rides starting near you** in the next 24 hours (uses your location)
- ✅ Trip details: route map, driver profile and rating, vehicle, road distance and driving time,
  your part of the journey, price per seat, preferences
- ✅ **Request a seat** with your own pickup/drop-off points on the route and a message
- ✅ Booking status timeline: Requested → Confirmed → Paid → Completed
- ✅ Cancel with clear refund rules (100% ≥24 h before departure, 50% between 2 and 24 h,
  0% under 2 h; always 100% if the driver cancels)
- ✅ Upcoming and previous trips

### Ride requests: two-way matching
Passengers don't only search; they can also **ask**, and drivers come to them.
- ✅ **Post a ride request:** from, to, date, a departure window (30 min to **3 hours**), seats and a note.
  Women verified for the women-only section can ask for women-only rides
- ✅ **Drivers see "People going your way"** on their trip: passengers whose pickup and drop-off are near the
  route, **in the right direction**, and whose window includes the time the driver **passes their pickup**
  (departure time + the part of the route driven before the pickup)
- ✅ **Privacy:** drivers see the first name, photo, rating and the **area** ("near Koramangala, Bengaluru"),
  never the exact address or phone number before the passenger accepts
- ✅ **Invite → Accept / Decline:** accepting books the seat straight away (same no-overbooking rule as normal
  bookings); other drivers' invites for that request are withdrawn; the driver is told either way.
  One invite per driver per request (no repeated invites after a "no")
- ✅ **Alerts:** when a new ride matching an open request is published, the passenger is notified at once
- ✅ Up to 5 open requests per passenger; requests expire when their window has passed
- ✅ Admin dashboard shows the number of **open ride requests** (passenger demand)

### Daily commuting
- ✅ **Repeat rides (driver):** Offer a ride → **Repeat this ride** → weekdays (e.g. Mon–Fri) and 1 to 8 weeks. Each
  day is created and published automatically about a week ahead, with the normal checks (verified driver and
  vehicle). **Stop** any time from My trips → As driver → *Repeating rides*; upcoming days nobody booked are cancelled
- ✅ **Saved routes / auto request (passenger):** save a regular journey once (with **I also travel back**, the
  return trip is saved in the same step and shown as one commute, paused or deleted together) (from, to, weekdays, a leave-between
  window of up to 3 hours, seats). When a ride that fits is published (including repeat-ride days), a **seat is
  requested automatically** and the passenger is notified; the driver accepts as usual. Saving a route also checks
  rides already published for the next week. Turn auto request off to get only a notification. Each ride is
  requested once per route (never again after a "no"), and never when the passenger already has a ride at that time
- ✅ **Live trip sharing:** during the trip the driver's app sends its position every 10 seconds while the trip
  screen is open; confirmed passengers see the car move on the map. **Share live trip with family** creates a link
  (sent by WhatsApp or copied) that opens in any browser without the app: the car on a map, the driver's first
  name, car and number plate. It stops working when the trip ends or when the person stops sharing; no location
  history is stored
- Limit: the driver's location is sent while the app is open on the trip screen (sending with the screen off needs
  background-location permission, not added yet). The share link only works for family once the server is online

### Women-only section
- ✅ **"Women only" tab on Find** (shown to women): rides by women drivers, for women passengers only,
  including "women-only rides near you"
- ✅ **Admin-verified:** a woman uploads a photo ID once (Profile → *Women-only rides*); an admin
  approves it in *Women verification*. A self-declared gender is not enough: only **verified** women
  can see, offer or book women-only rides (checked on the server, not just hidden in the app)
- ✅ **"Accept only female passengers":** a verified woman driver can turn this on once, and every
  ride she offers becomes women-only automatically. She can also mark a single ride as women-only
- ✅ Women-only badge on ride cards; men and unverified users never see these rides
- ✅ A verified woman's gender can't be changed from the app (stops anyone bypassing the check)

### Smart matching and maps
- ✅ A trip matches when its route passes **near both** your pickup and drop-off, **in the right
  direction** (worked out with PostGIS in the database)
- ✅ **Search by place name too:** searching "Vaniyambadi" also shows every ride that **names** Vaniyambadi as its
  start, a stop or its destination, however far its exact point is (still in the right direction); the card shows
  how far the pickup is, so the passenger decides. Spellings such as Bangalore/Bengaluru are treated as the same
- ✅ **Nothing on that date?** Rides on the same route on **other days** are shown instead (a 12:30 AM ride
  belongs to the next day, which is easy to miss)
- ✅ Real **road** route, distance and driving time (OSRM); straight-line fallback clearly labelled
- ✅ Place search that **forgives spelling** ("banglore", "chenai", "trichy") and works as you type (Photon), with **popular places** first (bus stands, railway stations, airports, big areas: list in `backend/src/main/resources/popular-places.json`), results near the map ranked higher, and "address under the pin" (Nominatim); all cached
- ✅ Map location picker with live address, "my location" blue dot, building-level addresses
- ✅ **Honest location:** keeps listening up to 8 s for the most accurate fix; if the device only has a rough
  guess (laptops have no GPS), the map zooms out to the uncertainty circle and says "Approximate location (±X km)"
  so the user drags the pin to the exact spot
- ✅ Route maps with start, stops, destination, your pickup and drop-off

### Bookings and fairness
- ✅ **No overbooking:** seats are taken safely even when many requests are accepted at the same
  moment (tested with 4 simultaneous accepts for the last seat)
- ✅ No duplicate requests; unanswered requests expire at departure
- ✅ Trips never started: shown as **"Not started"** once the departure time passes; **closed automatically 6 hours later**
  (completed if passengers were confirmed, so they can rate and report problems; otherwise expired). Setting: `CARPOOL_TRIP_AUTO_CLOSE_HOURS`
- ✅ **Ratings and reviews** both ways after each completed trip

### Chat and notifications
- ✅ **Real-time chat** between driver and passenger (only people on that booking), with read ticks,
  date dividers and quick replies
- ✅ Chat list with last message and unread count
- ✅ Clear **🚗 Driver / 👤 Passenger** badges on every chat, so you always know who you are talking to
- ✅ **In-app notifications** (live while the app is open) for requests, confirmations, rejections,
  cancellations, trip reminders 60 minutes before departure, trip started/completed, payments,
  refunds and verification results; unread badge and "mark all read"
- 🔑 **Push notifications** when the app is closed (Firebase is set up on the development machine;
  needs your own Firebase project on other setups)

### Payments 🔑
- 🔑 Pay after the driver accepts (UPI, card, wallet through Razorpay), test mode
- ✅ (built in) The amount always comes from the server; a payment counts only after the server checks
  Razorpay's signature; refunds follow the cancellation rules; payment history
- ✅ No card details are ever stored; live payments are blocked until explicitly enabled

### Driver plans: free rides, then subscribe or pay a small commission

Only **drivers** have a plan. **Passengers never pay a subscription**; they pay only for their seat.

| Stage | What the driver gets |
|---|---|
| **First 25 completed rides** (with at least one passenger) | Keeps **100%** of what passengers paid |
| **After that, no plan** | Can still drive. We keep **10%** of each booking paid in the app |
| **With a plan** (₹99 per month or ₹999 per year) | Keeps **100%** for the whole period |

- Plans are **prepaid** through Razorpay. They **never renew automatically**; the driver gets a reminder 3 days before the end.
- Passengers pay in the app. The money comes to the company, and the team sends each driver's share to their **UPI ID every week**.
- The driver sees everything in **Profile → Earnings & plan**: free rides left, plan, money due, money paid, and every ride's earnings.
- The *Offer a ride* screen shows a one-line hint: "12 free rides left", "Subscribed" or "10% commission".
- Notifications: at 5 free rides left, when free rides are used, after each paid ride, and when a payout is sent.
- Commission applies only to bookings **paid in the app**. Cash rides are between the driver and passenger.
- All numbers (25 rides, 10%, ₹99, ₹999) are **settings the team can change** in the admin portal.

### Refer friends

Everyone has a 6-letter code in **Profile → Refer friends**, with **Invite on WhatsApp** and **Copy** buttons.

1. A friend enters the code when signing up (or later in *Refer friends → Have a friend's code?*, before their first completed ride).
2. When the friend completes their **first ride** (as driver or passenger), **both** get **10 extra free rides**: 10 more rides with no commission when they drive.
3. Both get a notification. *Refer friends* lists each invited friend: "Waiting for first ride" or "+10 rides".

- A code can't be your own, a person can be referred only once, and two people can't use each other's codes.
- The 10 is a setting in the admin portal (**Plans & payouts → Settings**). Rewards already given keep their number.

### Offers & rewards

**Profile → Offers & rewards** gathers everything that saves people money:

- **Savings meter:** how much the person has saved with offers, plus free rides left (drivers) or bonus rides from referrals.
- **Ride passes:** each offer is shown as a ticket with the saving (e.g. *₹50 OFF*, *20% OFF*), its rules (first ride, bike
  rides only, minimum fare, end date) and the code to copy.
- **Have a code?** checks any code, including unlisted ones given out by the team or partners.
- **Earn more:** links to *Refer friends* and *Earnings & plan*.

**Using a code:** once the driver accepts, the booking's payment card has **Have an offer code?**. The card then shows
seat fare, offer saving and the amount to pay. The passenger always pays at least ₹1.

**Who pays for the discount:** the platform. The driver's earnings (and the commission) are worked out on the **full
fare**, so offers never cut driver income.

**Admin portal → Offers:** create codes (flat ₹ or %, with an optional cap), choose a minimum fare, first ride only,
car/bike only, uses per person, a total limit, start and end dates, and whether the code is listed in the app.
You can pause or resume a code and see how often each one was used and how much discount it gave. A code counts as used
only when the payment succeeds. If a code ends or runs out before the passenger pays, it is removed and they are told
before any money moves.

### Bike pooling

A bike or scooter owner shares the **one back seat** of their daily ride. It works like car pooling, with these differences:

| | Bike pooling |
|---|---|
| Vehicle | Add a **Two-wheeler** in My vehicles (rider + 1 passenger), fuel or electric, with a number-plate photo; RC checked by the team |
| Licence | Must cover **two-wheelers**. Choose *Car / Bike / Both* when uploading, or tap **Add** on the licence screen; the team approves bikes separately |
| Seats | Always **1** passenger |
| Distance and price | Up to **60 km**, at most about **₹3 per km** (cost-sharing, not a bike taxi). Admin settings |
| Helmet | The rider can tick **"I carry a spare helmet"**; passengers can filter for it |
| Find | Filter **All rides · Car · Bike**, plus **Spare helmet** for bikes. Bike rides show a 🏍️ badge |
| Pickup safety | The passenger checks the **number plate** (*Plate matches*) and shows a **4-digit pickup code**; the rider enters it to **Start ride** |
| Saved routes | Choose **Car or bike / Car only / Bike only** |
| Women-only | Works the same: a verified woman rider with women passengers only |
| Plan | Bike-only riders: **₹49 per month** or **₹499 per year** (same 25 free rides, then 10% commission without a plan) |

### Safety
- ✅ **SOS button:** alerts the admin team with your location, then offers to call 112 and to text
  your emergency contacts
- ✅ Emergency contacts (up to 5)
- ✅ **Report** and **block** users
- ✅ Phone numbers shared only between people on the same confirmed trip
- ✅ Admin verification of licences and vehicles; audit log of admin actions

### Admin dashboard
- ✅ Women verification queue: view the ID, approve, reject or revoke with a reason
- ✅ Dashboard: "needs attention" (SOS, pending licences, vehicles, women IDs, open reports) and
  platform numbers, with charts for 7/30/90 days (and a table view)
- ✅ Users: search, filter, details, **suspend / reactivate**
- ✅ Driver-licence and vehicle verification queues: view documents securely, approve / reject with a reason.
  Vehicles show the **photo next to the registration number** with the automatic plate-check result; approval
  needs the RC **and** the photo
- ✅ Trips (cancel with reason; passengers notified and refunded), bookings, payments (retry refunds),
  reports & complaints, SOS alerts (auto-refresh), platform activity log
- ✅ **Plans & payouts:** money due to each driver with their UPI ID, *Mark paid* with the UPI reference,
  subscriptions, payout history, plan settings; *Give free subscription* on a driver's page

### Legal: Terms of Service and Privacy Policy
- ✅ **Terms of Service** and **Privacy Policy** written for this app under Indian law (IT Act 2000, DPDP Act 2023,
  Consumer Protection e-commerce rules, Motor Vehicles Act): the platform is an intermediary for **cost-sharing**,
  rules for drivers and passengers, payments, refunds, driver plans, offers, the women-only section, SOS, data
  collected, who sees what, retention, user rights and the Grievance Officer
- ✅ Public web pages at **`/legal/terms`** and **`/legal/privacy`** on the backend (use the privacy URL in the Play
  Console). The text is in `backend/src/main/resources/legal/`. The refund rules on the page come from the same settings
  the server uses for refunds; the company name, address, emails, Grievance Officer and court city come from the
  `CARPOOL_LEGAL_*` settings (shown **highlighted in [brackets]** until set)
- ✅ **Accepting is required to sign up:** the sign-up checkbox links to both documents, and the server refuses a
  sign-up without it (`TERMS_NOT_ACCEPTED`). The accepted version and time are saved on the user
- ✅ **Existing users, and everyone after the terms change:** the app shows an *Our terms* screen (accept, or log
  out) until they accept. To publish new terms, edit the pages and change `CARPOOL_TERMS_VERSION`
- ✅ Links to both documents on the **About** page
- ⚠️ **Have a lawyer review** the text before launch. It is a careful draft, not legal advice

### Design and quality
- ✅ DriVIND brand (*Empty Seats, Full Journeys.*): teal `#0F766E`, saffron accent `#F59E0B`, maroon `#800000` for the V of the name (Dri·V·IND), soft mint-white background, Inter and Outfit fonts (name in Exo 2 with the flag-coloured IND and Ashoka wheel),
  light cards with 16px corners; dark mode follows the phone setting
- ✅ About page (how it works, safety, payments, version, licences)
- ✅ Works on phones; on a desktop browser it shows as a phone-width column
- ✅ Security: encrypted passwords, secure tokens, admin-only areas, rate limits, validated input,
  safe file uploads, secrets kept out of the code
- ✅ Automated tests: backend 35, mobile 15, admin 4, plus a 29-step end-to-end check

---

## 3. Women-only section: how it works

Women can travel only with women, inside the same app (no separate app or account). There are two parts:

- **The "Women only" tab** on the Find screen lists only rides by women drivers that are open to women only.
- **Women drivers can accept only women passengers.** They turn this on once and every ride they offer is
  women-only, or they mark a single ride as women-only.

To keep the section safe, **a profile gender of Female is not enough.** Every woman in the section is first
checked by the admin team with a photo ID.

### Who can do what

| | Can see women-only rides | Can book them | Can offer them |
|---|:-:|:-:|:-:|
| Man | ❌ | ❌ | ❌ |
| Woman, **not verified** (or under review) | ❌ | ❌ | ❌ |
| Woman, **verified by admin** | ✅ | ✅ | ✅ (needs driver verification as well) |

These rules are enforced **on the server** for search, nearby rides, booking and trip creation. Hiding the
rides in the app is not the only protection, so they can't be reached by calling the server directly.

### Step by step: the woman

1. **Set gender.** Profile → *Edit profile* → Gender **Female** → Save.
   (The *Women-only section* appears on the Profile screen only for women.)
2. **Upload ID.** Profile → **Women-only rides** → *Choose photo* → upload a clear photo of a government ID
   (Aadhaar, PAN, passport, voter ID or driving licence) showing her name and photo → *Submit for verification*.
   Status shows **ID under review**. The ID is never shown to other users.
3. **Wait for approval.** She gets a notification: *"Women-only section unlocked"* or *"not approved"* with the
   reason. If rejected she can upload again from the same screen.
4. **Find women-only rides.** Find screen → switch at the top **All rides | Women only** → choose
   **Women only** → search as usual. "Rides near you" also changes to "Women-only rides near you".
   (Before she is verified, the tab shows a 🔒 lock and tapping it explains how to verify.)
5. **Offer women-only rides (if she drives).** After driver and vehicle verification:
   - *Every ride:* Profile → **Women-only rides** → turn on **Accept only female passengers**. All rides she
     offers from now on are women-only automatically.
   - *One ride only:* Offer a ride → Preferences → turn on **Women passengers only**.

### Step by step: the admin

1. Admin dashboard → **Women verification** (the left menu, or the *Women verification* card under
   "Needs attention" on the dashboard).
2. Open **View ID** and check that it shows a woman whose name matches the account.
3. **Approve**, or **Reject** with a reason she will see (for example "photo is blurry").
   An approved woman can be **revoked** later the same way.
4. Approving sets her profile gender to Female. Rejecting or revoking turns off
   "Accept only female passengers". Every decision is saved in *Platform activity*.

### What the user sees

| Where | What |
|---|---|
| Find screen (women only) | **All rides / Women only** switch; lock icon until verified |
| Ride cards and trip details | Pink **♀ Women only** badge |
| Profile | *Women-only section* with status: Verify your ID to unlock / ID under review / Not approved: reason / Verified |
| Offer a ride | **Women passengers only** switch (verified women); a link to verify for others |
| Women-only rides screen | Explanation, ID upload, status and the **Accept only female passengers** switch |

### Safety details
- A verified woman **can't change her gender** in the app. Changing it would get round the checks, so
  she must contact support instead.
- Turning a ride women-only does not remove passengers who were **already accepted** on that ride.
- ID photos are stored privately (MinIO), and only the woman herself and admins can open them.

### For developers
- Database: table `women_verifications`, column `user_profiles.female_passengers_only`
  (migration `V5__women_verification.sql`). Trips use the existing `trips.women_only` column.
- App API: `GET/POST /api/v1/me/women-verification` (upload field `document`),
  `GET /api/v1/me/women-verification/document`, `PUT /api/v1/me/women-preferences`
  `{"femalePassengersOnly": true}`; search and nearby accept `womenOnly=true`.
- Admin API: `GET /api/v1/admin/women-verifications?status=PENDING`, `…/{id}/document`,
  `POST …/{id}/approve`, `POST …/{id}/reject` `{"reason": "…"}`.
- `GET /api/v1/me` returns `women: {status, rejectionReason, verified, femalePassengersOnly}`.
- Tests: `backend/src/test/java/com/carpooling/WomenOnlyTests.java`.

---

## 4. Pending work

### A. Needs your decision or account
| Item | Why it matters | What to do |
|---|---|---|
| Final **app name, logo and icon** | Store listing and brand | Decide; changes are in a few files (README → Branding) |
| **Razorpay** account and KYC | Online payments | Create an account; test keys first, live keys after KYC |
| **Driver payouts** | Built: weekly manual UPI payouts recorded in the admin portal | Later, Razorpay Route can automate them (needs business KYC). Check with a CA about GST on commission and subscriptions |
| **Refund rules** | Fairness to drivers and passengers | Confirm or change 100% / 50% / 0% (one setting each) |
| **Firebase Blaze plan** | Real SMS codes | Enable when launching (paid per SMS) |
| Terms of Service and Privacy Policy | Required for the stores and by law | **Drafted and built in** (see *Legal* in section 2). Have a lawyer review the text, then fill in the company name, address, support email, Grievance Officer and court city (`CARPOOL_LEGAL_*` settings) |
| **ID photo policy** for the women-only section | ID photos are personal data (India's DPDP Act) | The Privacy Policy promises deletion within 30 days after verification ends or the account is deleted: confirm, and set up that deletion (it is manual today) |

### B. Needed before going live
- Put the backend **online** with **HTTPS** (see section 4)
- Production settings: real SMS codes, Swagger off, strong secrets, backups
- **Release signing key** for Android and the store listing; iOS build on a Mac
- Own **OSRM** (routing) and **Photon / Nominatim** (place search) servers, or paid providers, once usage grows
  (the free public servers are for development only)
- Admin two-factor login; monitoring and alerts

### C. Recommended improvements (not blocking)
- "Load more" for long lists (notifications, payments, reviews)
- Choose an email service (Brevo, Gmail, Zoho, Amazon SES) so email codes are really sent (verification itself is built)
- In-app setting to change the server address (today a new APK is needed when the test computer's IP changes)
- More automated tests for screens, payments and reminders
- A message broker if more than one backend server runs at once (live chat currently assumes one server)

---

## 5. How to make the app live

Today everything runs on one computer, so only devices on the same Wi-Fi can use it, and only
while that computer is on. To serve real users anywhere, the backend moves to an always-on server.

### Target setup
```
 Phones (Play Store / App Store)          Admin team (browser)
            │  https://api.yourapp.in            │  https://admin.yourapp.in
            ▼                                    ▼
 ┌──────────────────────── Cloud server (Linux VPS) ───────────────────────┐
 │  Caddy or Nginx  (HTTPS certificates from Let's Encrypt, free)           │
 │     ├── Backend API (Spring Boot, Docker)                                │
 │     └── Admin dashboard (built static files)                             │
 │  PostgreSQL + PostGIS · Valkey · MinIO  (Docker, data on disk volumes)   │
 │  Daily database backups → separate storage                               │
 └──────────────────────────────────────────────────────────────────────────┘
   External: Firebase (push + SMS) · Razorpay (payments) · OSRM / Nominatim (maps)
```

### Step 1: Server and domain
1. **Rent a Linux server (VPS):** Ubuntu, 2 vCPU / 4 GB RAM / 80 GB disk is enough to start
   (e.g. Hetzner, DigitalOcean, AWS Lightsail, Hostinger, OVH).
2. **Buy a domain** (e.g. `yourapp.in`) and point two names at the server's IP:
   `api.yourapp.in` (backend) and `admin.yourapp.in` (dashboard).

### Step 2: Install and deploy
1. Install Docker on the server and copy the project (or `git clone` it).
2. Create the server's `.env` with **new, strong** secrets (never reuse development values) and:
   ```
   CARPOOL_OTP_PROVIDER=firebase
   CARPOOL_API_DOCS_ENABLED=false
   CARPOOL_CORS_ORIGINS=https://admin.yourapp.in
   RAZORPAY_ALLOW_LIVE=false        # true only after Razorpay KYC and testing
   ```
3. Start PostgreSQL/PostGIS, Valkey and MinIO with Docker Compose (the `local-db` profile works on a
   server too), keeping their ports private (not open to the internet).
4. Build and run the backend (as a Docker container or `java -jar`), and build the dashboard
   (`npm run build`) with `admin/src/app/core/config.ts` pointing at `https://api.yourapp.in`.
5. Put **Caddy** (simplest; automatic HTTPS) or **Nginx + Let's Encrypt** in front, enable
   `server.forward-headers-strategy=framework` in the backend so rate limits see real client IPs, and
   allow WebSocket traffic for `/ws`.
6. Open only ports 80 and 443 in the server firewall.
7. Set up **daily database backups** (`pg_dump`) copied off the server, and test a restore once.

> The project does not include production deployment files yet (production Docker Compose,
> Caddy/Nginx config, backend Dockerfile, backup script). They are the first item to prepare
> before launch.

### Step 3: Turn on the real services
| Service | What to do |
|---|---|
| **Firebase SMS** | Upgrade to Blaze, enable Phone sign-in, add your Android app's SHA-1/SHA-256 fingerprints |
| **Firebase push** | Service-account key on the server, path in `FCM_SERVICE_ACCOUNT_FILE` |
| **Razorpay** | Complete KYC → live keys → webhook `https://api.yourapp.in/api/v1/webhooks/razorpay` → `RAZORPAY_ALLOW_LIVE=true` |
| **Maps** | Self-host OSRM and Nominatim for your region (e.g. India extract) or use a paid provider; for heavy map use, a paid tile provider |

### Step 4: Release the mobile app
1. **Create a release signing key** (keep it and its passwords safe; losing it means you cannot update
   the app):
   ```powershell
   keytool -genkey -v -keystore upload-keystore.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   ```
   and configure `mobile/android/key.properties` (git-ignored) for release signing.
2. **Build for the Play Store**, pointing at the live server:
   ```powershell
   cd mobile
   flutter build appbundle --release --dart-define=API_BASE_URL=https://api.yourapp.in
   ```
   (For sharing directly with testers: `flutter build apk --release --dart-define=...`.)
3. **Google Play Console** (one-time USD 25): create the app, store listing (name, icon, screenshots,
   description), privacy policy URL, data-safety form, content rating. Release to **internal testing**
   → **closed testing** → **production**.
4. **iOS** (needs a Mac and an Apple Developer account, USD 99/year): `flutter build ipa`, upload with
   Xcode, TestFlight testing, then App Store review.

### Step 5: Before opening to everyone
- Test the full flow on real phones against the live server (sign-up with real SMS, publish, book,
  chat, pay with test keys, refund, SOS, admin approvals).
- Check the [launch checklist](#7-launch-checklist) and [SECURITY.md](SECURITY.md).

### Quick option: test with friends before a full launch
Do steps 1–2 only, build a **release APK** pointing at `https://api.yourapp.in`, and share the APK
link. Anyone can install it and use it from anywhere, with no store listing needed yet.

---

## 6. Estimated running costs

Approximate, to help planning; check current prices with each provider.

| Item | Typical cost |
|---|---|
| Linux server (2 vCPU / 4 GB) | ₹500–1,500 per month |
| Domain name (`.in` / `.com`) | ₹500–1,200 per year |
| HTTPS certificates (Let's Encrypt) | Free |
| Firebase push notifications | Free |
| Firebase phone sign-in (SMS) | Paid per SMS (varies by country; check Firebase pricing) |
| Razorpay | Free to set up; a fee per successful payment |
| Google Play developer account | USD 25 once |
| Apple developer account (iOS) | USD 99 per year |
| Maps | Free public services for small use; your own server or a paid plan as usage grows |
| Off-server backups (object storage) | Usually under ₹200 per month for a small database |

---

## 7. Launch checklist

**Server**
- [ ] Backend, database, Valkey and MinIO running on the server; only ports 80/443 open
- [ ] HTTPS working for `api.` and `admin.` domains; WebSocket `/ws` works through the proxy
- [ ] New strong secrets in the server `.env` (JWT, database, Valkey, MinIO, admin password)
- [ ] `CARPOOL_OTP_PROVIDER=firebase`, `CARPOOL_API_DOCS_ENABLED=false`, `CARPOOL_CORS_ORIGINS` = admin domain
- [ ] Daily database backups, and one restore tested
- [ ] Monitoring: uptime check on `/actuator/health`, disk space, error logs

**Services**
- [ ] Firebase: Blaze plan, Phone sign-in, app fingerprints, push key on the server
- [ ] Razorpay: KYC done, live keys, webhook configured and tested, then `RAZORPAY_ALLOW_LIVE=true`
- [ ] Maps: own or paid routing / place search if traffic is significant

**Mobile app**
- [ ] Final name, icon and colours
- [ ] Release signing key created and backed up safely
- [ ] App bundle built with the live `API_BASE_URL`
- [ ] Terms and Privacy Policy reviewed by a lawyer, `CARPOOL_LEGAL_*` settings filled in, `/legal/privacy` URL given in the Play Console
- [ ] Play Store listing, data-safety form, content rating; internal → closed → production testing
- [ ] (iOS) TestFlight and App Store review

**Operations**
- [ ] Admin team trained on verification, reports and SOS handling
- [ ] Support contact (email/phone) shown in the app and store listing
- [ ] Plan for responding to SOS alerts quickly
