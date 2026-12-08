# How the Carpooling App Works

A simple guide to everything the app does, for anyone: team members, partners, testers.
No technical knowledge needed.

> Want the technical details, what's pending, or how to go live? See [PRODUCT_GUIDE.md](PRODUCT_GUIDE.md).
> Want to install and run it? See the [README](../README.md).

## Contents
1. [The idea](#1-the-idea)
2. [The three parts](#2-the-three-parts)
3. [Signing up](#3-signing-up)
4. [Becoming a driver](#4-becoming-a-driver)
5. [Offering a ride](#5-offering-a-ride-driver)
6. [Finding a ride](#6-finding-a-ride-passenger)
7. [Ride requests: drivers invite passengers](#7-ride-requests-drivers-invite-passengers)
8. [After booking: chat, pay, travel, rate](#8-after-booking-chat-pay-travel-rate)
9. [Cancelling and refunds](#9-cancelling-and-refunds)
10. [Women-only rides](#10-women-only-rides)
11. [Safety](#11-safety)
12. [Notifications](#12-notifications)
13. [Maps, places and your location](#13-maps-places-and-your-location)
14. [Things the app does automatically](#14-things-the-app-does-automatically)
15. [The admin portal](#15-the-admin-portal)
16. [A day in the app (example)](#16-a-day-in-the-app-example)
17. [Questions people ask](#17-questions-people-ask)

---

## 1. The idea

Many people drive between towns and cities with **empty seats**. Others need to travel the **same way**.

- **Drivers** share the trip they're already making and earn back fuel money.
- **Passengers** get a cheaper, more comfortable ride than a bus or taxi.
- Everyone is **verified** and the app has **safety features** built in.

**One account can be both** a driver and a passenger.

---

## 2. The three parts

```
 📱 Mobile app                       🖥️ Admin portal (website)
 drivers & passengers                the platform team
            \                         /
             ▼                       ▼
          🧠 Server: all the rules, matching, security
```

| Part | Who uses it | What it's for |
|---|---|---|
| **Mobile app** | Drivers and passengers | Offer rides, find rides, book, chat, pay, rate |
| **Admin portal** | Your team | Approve drivers, vehicles and women IDs; watch activity; handle SOS and complaints |
| **Server** | Both, behind the scenes | Keeps the data, applies every rule, matches rides, sends notifications |

The app's tabs: **Find** · **My trips** · **Chats** · **Profile**.

---

## 3. Signing up

1. Open the app → **Sign up**.
2. Enter **name**, **gender** (Female / Male / Other), **mobile number**, optional email and a **password**.
3. Tap **Verify mobile number** → enter the **6-digit code** sent to the phone (OTP).
4. Done. You're logged in.

- **Forgot password?** Log in screen → *Forgot password* → enter your phone number or verified email → code → new password.
- **Email (optional):** add it in Edit profile, then Profile → Email → **Verify** (a 6-digit code goes to your inbox).
  Once verified you can **log in with your phone number or your email**.
- **Profile:** photo, name, email, gender, date of birth, a short bio, your rating and "member since".

---

## 4. Becoming a driver

Anyone can be a passenger right away. To **offer** rides, the team must check you first. This takes one time only.

| Step | Where | What |
|---|---|---|
| 1 | Profile → **Driving licence** | Licence number, expiry date and a photo of the licence |
| 2 | Profile → **My vehicles** → Add vehicle | **Two-wheeler or four-wheeler**, **fuel or electric**, make, model, colour, year, registration number, **seats (including you)**, a **photo of the vehicle showing its number plate**, and a photo of the RC |
| 3 | Admin portal | The team **approves** the licence and the vehicle |
| ✅ | | You get a **✔ Verified driver** badge and can publish rides |

> Nobody is shown as "verified" until the team has really approved their documents.
> If you change a vehicle's registration, model or seats later, it's checked again.
>
> **Number-plate check:** in the phone app, the plate in your photo is read automatically and must match the
> registration number you typed, or the vehicle can't be saved. Take the photo close, in good light, with the
> whole plate in view. The team also compares the photo with the number before approving.

---

## 5. Offering a ride (driver)

Tap **Offer a ride**, then fill in:

- **Start** and **destination**, with up to **5 stops** on the way
- **Date and time** of departure
- **Vehicle** and **seats offered** (at most the car's seats minus you; the app explains if you hit the limit)
- **Price per passenger**
- **Preferences:** smoking, pets, music, luggage, women passengers only
- **Notes** for passengers

Then **Publish** (or **Save as draft**). The app works out the real **road route, distance and driving time**.

**After publishing, the driver can:**
- See **seat requests** → **Accept** or **Decline**
- See **People going your way** (passengers who need a ride on this route) → **Invite** them ([section 7](#7-ride-requests-drivers-invite-passengers))
- **Edit** the ride (route, time and price lock once someone has booked) or **Cancel** it
- On the day: **Start trip** → **Complete trip**

---

## 6. Finding a ride (passenger)

On **Find**:

1. **Leaving from** and **Going to**. Search a place or pick it on the map (or tap 🎯 for your location).
2. **Date** and **number of seats** → **Search rides**.

**Which rides show up?** A ride appears when it goes the **same direction** and:

| Match type | Example |
|---|---|
| Its route passes **near** your pickup and your drop | You're in Ambur; the ride Vaniyambadi → Bengaluru passes through Ambur |
| It **names your place** as its start, a stop or its destination | You search "Vaniyambadi": every ride from or through Vaniyambadi shows, however far its exact point is |

- You don't need to start where the driver starts; you can **join on the way**.
- Each card shows how far the pickup is from the route, so **you decide** if it suits you.
- **Pickup within** chips (1 to 20 km) widen or narrow the search.
- **Nothing on that date?** The app shows rides on the **same route on other days**.
  Tip: a ride at **12:30 AM belongs to the next day**.
- **Rides starting near you:** on Find, rides leaving near you in the next 24 hours.

**Booking:** open a ride → see the route map, driver, rating, vehicle, your part of the journey and price →
**Request a seat** (you can set your own pickup and drop on the route, and add a message) → the driver **accepts**.

---

## 7. Ride requests: drivers invite passengers

Requests work **both ways**:

```
 Passenger ── requests a seat ──▶ Driver      (passenger asks)
 Driver ───── invites ──────────▶ Passenger   (driver asks)
              either way → seat booked → chat → travel
```

**When no ride suits you, post a ride request:**
1. Find → yellow card **"Can't find a ride?" → Post** (or *Post a ride request* on an empty search).
2. Enter from, to, date, the **earliest time** you can leave and **how flexible** you are (30 min, 1 h, 2 h or 3 h), seats and a note.
3. **Post.** Your request is visible to drivers going your way.

**What happens next:**
- A driver going your way **at that time** sees you under **People going your way** on their ride and taps **Invite**.
- You get **"A driver can take you"** → open **My ride requests** → **Accept** (seat booked straight away) or **Decline**.
- If a **new matching ride is published** later, you get **"A ride matches your request"** straight away.
- If matching rides already exist, your request shows **"N rides already going your way"**.

**Privacy:** drivers see only your **first name, photo, rating and area** (for example "near Koramangala, Bengaluru").
Your exact address and phone number are shared **only after you accept**.

**Rules:** up to 5 open requests per person; requests expire when their time window has passed; a driver can
invite you once per ride (no repeated invites after a "no").

### Daily travellers: repeat rides and saved routes

- **Drivers who travel the same way often:** in *Offer a ride*, turn on **Repeat this ride**, pick the days
  (for example Mon–Fri) and for how many weeks. Each day's ride is published automatically, a week ahead.
  Stop it any time in My trips → As driver → *Repeating rides*.
- **Passengers who travel the same way often:** Find → **Daily routes** → **Save a route** (from, to, days, the time
  you can leave). When a ride that fits is published, **we request a seat for you automatically** and tell you.
  The driver still accepts or declines. Prefer to choose yourself? Turn off auto request and you'll just be notified.
- **Going and coming back:** turn on **I also travel back** in the same form and pick the return time (for example
  6:00 PM). The app watches for rides both ways and shows them as one *Commute* card; pausing or deleting it
  affects both directions.

---

## 8. After booking: chat, pay, travel, rate

| Step | What happens |
|---|---|
| **Confirmed** | Both are notified. **Chat** opens. Phone numbers are shared only between people on the same ride |
| **Chat** | Real-time messages with read ticks and quick replies. Each chat shows clearly who is the **🚗 Driver** and who is the **👤 Passenger** |
| **Pay** | Pay in the app (UPI, card, wallet through Razorpay). The server checks every payment is genuine |
| **1 hour before** | Reminder notification to the driver and passengers |
| **On the day** | Driver taps **Start trip** (status: *On the way*), then **Complete trip** |
| **After** | Both **rate** each other ⭐ and can leave a review |

**No overbooking:** even if several people are accepted for the last seat at the same moment, only one gets it.

---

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

---

### Refer friends

Everyone has a 6-letter code in **Profile → Refer friends**, with **Invite on WhatsApp** and **Copy** buttons.

1. A friend enters the code when signing up (or later in *Refer friends → Have a friend's code?*, before their first completed ride).
2. When the friend completes their **first ride** (as driver or passenger), **both** get **10 extra free rides**: 10 more rides with no commission when they drive.
3. Both get a notification. *Refer friends* lists each invited friend: "Waiting for first ride" or "+10 rides".

- A code can't be your own, a person can be referred only once, and two people can't use each other's codes.
- The 10 is a setting in the admin portal (**Plans & payouts → Settings**). Rewards already given keep their number.

---

### Bike pooling

A bike or scooter owner shares the **one back seat** of their daily ride. It works like car pooling, with these differences:

| | Bike pooling |
|---|---|
| Vehicle | Add a **Two-wheeler** in My vehicles (rider + 1 passenger), with a number-plate photo; RC checked by the team |
| Licence | Must cover **two-wheelers**. Choose *Car / Bike / Both* when uploading, or tap **Add** on the licence screen; the team approves bikes separately |
| Seats | Always **1** passenger |
| Distance and price | Up to **60 km**, at most about **₹3 per km** (cost-sharing, not a bike taxi). Admin settings |
| Helmet | The rider can tick **"I carry a spare helmet"**; passengers can filter for it |
| Find | Filter **All rides · Car · Bike**, plus **Spare helmet** for bikes. Bike rides show a 🏍️ badge |
| Pickup safety | The passenger checks the **number plate** (*Plate matches*) and shows a **4-digit pickup code**; the rider enters it to **Start ride** |
| Saved routes | Choose **Car or bike / Car only / Bike only** |
| Women-only | Works the same: a verified woman rider with women passengers only |
| Plan | Bike-only riders: **₹49 per month** or **₹499 per year** (same 25 free rides, then 10% commission without a plan) |

---

## 9. Cancelling and refunds

| Who cancels | When | Refund to passenger |
|---|---|---|
| Passenger | 24 hours or more before departure | **100%** |
| Passenger | Between 2 and 24 hours before | **50%** |
| Passenger | Less than 2 hours before | **0%** |
| Driver (or the admin team) | Any time | **100%**, always |

The percentages are settings the team can change.

---

## 10. Women-only rides

Women can travel **only with women**, inside the same app.

- **Women only tab:** women see two cards on Find, **All rides** and **Women only**. Women only lists rides by
  women drivers that are open to women only.
- **Women drivers can accept only women passengers:** turn it on once (Profile → *Women-only rides* →
  **Accept only female passengers**) and every ride you offer is women-only. Or mark a single ride as women-only.
- Women-only rides show a pink **♀ Women only** badge.

**Verified, not just declared.** Choosing "Female" isn't enough. To use this section:
1. Profile → **Women-only rides** → upload a clear photo of a government ID (Aadhaar, PAN, passport, voter ID or licence).
2. The team checks it and **approves** (or rejects, with a reason you can fix and upload again).
3. Until then the Women only tab shows a 🔒 and explains how to verify.

| | See women-only rides | Book them | Offer them |
|---|:-:|:-:|:-:|
| Men | ❌ | ❌ | ❌ |
| Women, not yet verified | ❌ | ❌ | ❌ |
| Women verified by the team | ✅ | ✅ | ✅ (if also a verified driver) |

The ID is **never shown to other users**. A verified woman can't change her gender in the app.

---

## 11. Safety

- **Live trip sharing:** on your ride, tap **Share live trip with family** and send the link on WhatsApp. Family open
  it in any browser (no app needed) and see the car moving on a map, with the driver's name, car and number plate.
  The link stops working when the trip ends or when you stop sharing.
- **SOS button** (red, on ride screens): alerts the team with your location, then offers to **call 112** and
  **text your emergency contacts**.
- **Emergency contacts:** up to 5 people (Profile → Emergency contacts).
- **Report** a user (with a reason) or **block** them. Blocked people can't see your rides or book with you.
- **Verified drivers and vehicles**, checked by the team.
- **Phone numbers** are shared only between people on the same confirmed ride.
- **Women-only rides** for women who prefer them.
- **Ratings** after every ride keep everyone accountable.

---

## 12. Notifications

You're notified for: seat requests, confirmations, rejections, cancellations, invites, matching rides,
chat messages, reminders 1 hour before, trip started and completed, payments, refunds and verification results.

- **In the app:** the 🔔 shows a count; tap a notification to jump to the right screen.
- **On the phone:** push notifications arrive even when the app is closed (needs Firebase set up).

---

## 13. Maps, places and your location

- **Place search forgives spelling:** "banglore", "bangalor", "chenai", "trichy", "vaniambadi" all work.
  Results appear as you type.
- **Popular places first:** typing a city suggests its main pickup points, such as bus stands, railway stations,
  the airport and big areas (for example Majestic, KSR Station, Kempegowda Airport, Electronic City, Silk Board).
- **Pick on the map:** drag the map; the **pin is always the centre**, and the address underneath updates.
- **Your location (🎯):** phones with GPS are accurate to a few metres. A **laptop/desktop browser has no GPS**
  and only *guesses* from the internet connection, sometimes another town. The app then says
  **"Approximate location (±X km)"** so you can move the pin to your exact spot.
- **Route maps** show start, stops, destination, your pickup and your drop.

---

## 14. Things the app does automatically

| What | When |
|---|---|
| Reminder to driver and passengers | 1 hour before departure |
| Unanswered seat requests close | At departure time |
| Ride shows **"Not started"** | When the departure time passes and the driver hasn't tapped Start |
| Ride is **closed** | 6 hours after departure if never completed: marked *completed* if it had passengers (so they can rate, or report a problem), otherwise *expired* |
| Ride requests expire | When their time window has passed |
| Passengers are alerted | When a ride matching their posted request is published |
| Other drivers' invites are withdrawn | When the passenger accepts one invite |

---

## 15. The admin portal

A website for your team (log in with the admin account).

| Page | What the team does there |
|---|---|
| **Dashboard** | "Needs attention" (SOS, pending licences, vehicles, women IDs, reports), platform numbers, charts and a Recent activity tab |
| **Users** | Search people, see details, **suspend** or reactivate accounts |
| **Driver verification** | View the licence photo → **Approve** or **Reject** with a reason |
| **Vehicle verification** | See the vehicle photo next to the registration number, with the automatic plate check (✓ matched / ✗ does not match / not checked) → view documents → **Approve** or **Reject** |
| **Women verification** | View the ID → **Verify**, **Reject** or **Revoke** |
| **Trips / Bookings / Payments** | See everything; cancel a trip (passengers refunded); retry a failed refund |
| **Plans & payouts** | Who is owed money and their UPI ID → send it, type the UPI reference, **Mark paid**. Also: subscriptions, payout history, and the plan settings (free rides, commission %, prices). A driver's page has **Give free subscription** |
| **SOS alerts** | Live list of emergencies with location → mark resolved after confirming the person is safe |
| **Reports & complaints** | Review reports from users and record the action taken |
| **Platform activity** | A full log of who did what and when |

---

## 16. A day in the app (example)

1. **Ravi** (verified driver) publishes **Vaniyambadi → Bengaluru, 8:00 AM, 3 seats, ₹300**.
2. **Priya** in Ambur (on the route) searches *Ambur → Bengaluru*, finds Ravi's ride and **requests a seat**. Ravi **accepts**.
3. **Meera** couldn't find a ride yesterday, so she **posted a request**: *Vaniyambadi → Bengaluru, 7:30–9:30 AM*.
   She was **alerted** when Ravi published. Ravi also sees her under **People going your way** and **invites** her.
   She taps **Accept**.
4. Everyone **chats** to agree the pickup point and **pays** in the app.
5. 7:00 AM: everyone gets a **reminder**. 8:00 AM: Ravi taps **Start trip**.
6. In Bengaluru Ravi taps **Complete trip**, and they **rate** each other.
7. The team sees it all on the **admin dashboard**.

---

## 17. Questions people ask

**Why can't I find a ride I know exists?**
Check the **date** (12:30 AM is the next day) and the **direction**. The app also shows rides on other days when
nothing matches your date. Try a wider **Pickup within** distance.

**Why can't I offer more seats?**
Seats are limited by your vehicle's registered seats minus you. If the number is wrong, fix it in **My vehicles**
(the vehicle is checked again).

**Why is my location wrong on a laptop?**
Laptops have no GPS and guess from the internet connection. Move the map to your spot; on a phone with GPS it's exact.

**Why does my ride still say "Not started"?**
The driver didn't tap **Start trip**. The app closes it automatically 6 hours after departure.

**Can I be a driver and a passenger?**
Yes, with the same account. My trips has **As passenger** and **As driver** tabs.

**Is my phone number public?**
No. It's shared only with people on the same confirmed ride.

**Do I need a separate app for women-only rides?**
No. It's inside the same app, for women verified by the team.
