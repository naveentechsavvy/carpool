# DriVIND: Google Play listing

Copy these into Play Console. The graphics are in this folder.

| Item | File |
|---|---|
| App icon 512 × 512 | `icon-512.png` |
| Feature graphic 1024 × 500 | `feature-graphic-1024x500.png` |
| Phone screenshots (2 to 8, 1080 × 1920 or similar) | still to be captured from the live app |

---

## Main store listing

**App name** (max 30): `DriVIND`

**Short description** (max 80):
```
Share rides between cities and split the cost. Empty seats, full journeys.
```

**Full description** (max 4000):
```
DriVIND: Empty Seats, Full Journeys.

Driving between cities with empty seats? Offer them to people travelling the same way and share the fuel cost. Need a ride? Find a verified driver already going your way, often for less than a bus ticket.

FIND A RIDE
• Search by pickup, drop-off and date. A ride matches when its route passes near both points, in the right direction.
• Search by place name too: towns along the way show up, not just the start and end.
• Nothing on your date? See rides on the same route on other days.
• See the route map, driving time, the driver's rating and the vehicle before you book.

OFFER A RIDE
• Publish a trip in a minute: start, stops, destination, time, seats and price per seat.
• Repeat your daily commute automatically.
• You choose who rides with you: accept or decline each request.
• Your first 25 rides are free of any commission.

SAFETY FIRST
• Every driver's licence and vehicle is checked by our team before they can publish a ride.
• Women-only rides: verified women can offer and book rides with women only.
• Your exact address is never shown to others before a booking is confirmed.
• Ratings and reviews both ways after every trip.
• Block or report anyone, at any time.

SIMPLE AND FAIR
• Real-time chat with your driver or passenger to agree on the pickup point.
• Notifications for requests, confirmations and a reminder before departure.
• No overbooking: a seat is only yours once it is confirmed.
• Clear cancellation rules.

Fewer cars on the road, lower costs for everyone and new people to travel with. Share the journey with DriVIND.

Questions? Write to support@drivind.com
```

**App category:** Travel & Local
**Tags:** Carpooling, Ride sharing, Travel
**Contact email:** support@drivind.com
**Website:** https://drivind.com
**Privacy policy URL:** https://drivind.com/privacy.html (redirects to https://api.drivind.com/legal/privacy)

---

## App content (Policy section)

**Account deletion URL:** https://drivind.com/delete-account.html
(Users can also delete their account in the app: Profile → Delete account.)

**App access:** some functionality is restricted (login needed). Give Google a test account:
```
Phone number: <a test number you create>
Password:     <its password>
Notes: Log in with phone number and password. The account is a verified driver
       and passenger, so you can search, book and publish rides.
```

**Ads:** No, the app does not contain ads.

**Content rating questionnaire:** category "Utility, Productivity, Communication or Other".
Answer Yes only to: *users can interact or exchange information* (chat between driver and passenger)
and *shares user location with other users* (pickup area). Expected rating: Everyone / 3+ with
"Users Interact". 

**Target audience:** 18 and over only (the app is for adults travelling with strangers).

**News app:** No. **COVID-19 tracing app:** No. **Government app:** No.
**Financial features:** None (payments go through Razorpay; the app is not a financial service).

---

## Data safety form

Data is **encrypted in transit** (HTTPS): Yes.
Users can **request deletion**: Yes (in the app and at the account deletion URL).

| Data type | Collected | Shared with third parties | Purpose | Optional? |
|---|---|---|---|---|
| Name | Yes | No | Account management, app functionality | Required |
| Email address | Yes | No | Account management (login, password reset) | Optional |
| Phone number | Yes | No | Account management (login, verification) | Required |
| Gender, date of birth (other personal info) | Yes | No | App functionality (women-only rides) | Optional |
| Approximate and precise location | Yes | No | App functionality (pickup, matching, maps) | Required for search |
| Photos (profile, licence, vehicle, ID) | Yes | No | App functionality, fraud prevention / safety | Optional* |
| In-app messages | Yes | No | App functionality (chat) | Optional |
| Purchase history | Yes | No | App functionality (bookings, payments) | Required |
| App interactions / ratings | Yes | No | App functionality | Optional |
| Device or other IDs (push token) | Yes | No | App functionality (notifications) | Optional |

\* Required for drivers (licence and vehicle) and for the women-only section (photo ID).

Payment card / UPI details are handled by Razorpay and are **not** collected by the app.
Phone verification uses Firebase Authentication (Google) as a service provider, which Play does not count as "sharing".

---

## Before you submit

- [ ] Backend running at `https://api.drivind.com` (HTTPS)
- [ ] Real SMS login set up (Firebase phone auth: `CARPOOL_OTP_PROVIDER=firebase`, `FIREBASE_PROJECT_ID`, `google-services.json`)
- [ ] Legal details set on the server: `CARPOOL_LEGAL_COMPANY_NAME`, `CARPOOL_LEGAL_ADDRESS`, `CARPOOL_SUPPORT_EMAIL`
      (otherwise the privacy policy shows placeholders such as "[Company legal name]", and Google rejects it)
- [ ] `drivind.com` serving the `website/` folder; `support@drivind.com` and `privacy@drivind.com` receiving mail
- [ ] Test account created for Google's reviewers
- [ ] 2 to 8 phone screenshots
- [ ] Closed test with at least 12 testers for 14 days (new personal developer accounts)
- [ ] Upload `build/app/outputs/bundle/release/app-release.aab`, built with
      `flutter build appbundle --release --dart-define=API_BASE_URL=https://api.drivind.com`
