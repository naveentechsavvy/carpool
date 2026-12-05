# Security review (Phase 11)

What is in place, what was verified by tests, and what remains before production.

## In place

| Area | Implementation | Verified by |
|---|---|---|
| Passwords | BCrypt (cost 12); 8–72 chars, letters + digit; never logged or returned | `AuthAndSecurityTests.registerLoginAndProfile` |
| Phone ownership | OTP: dev provider (hashed code in Valkey, 5 min TTL, 5 attempts) or Firebase ID token verified with Google's keys | `wrongOtpIsRejected…` |
| Sessions | 15-min HS256 access JWT (issuer + audience checked) + 30-day refresh token stored only as SHA-256, rotated on every use; **reuse of an old refresh token revokes all sessions** | `refreshTokenRotatesAndReuseRevokesEverything` |
| Account status | Suspension/deactivation takes effect on the next request (not after token expiry) | `suspendedUserIsLockedOutImmediately` |
| RBAC | `/api/v1/admin/**` needs ROLE_ADMIN in the filter chain **and** `@PreAuthorize` on the controller | `adminApisRequireAdminRole`, e2e |
| Object-level access | Bookings, chats, trip participants (phones), vehicle documents, draft trips: only the people involved (others get 404/403) | `fullBookingLifecycle`, e2e |
| Rate limiting (Valkey) | Login per IP and failures per phone, OTP per phone and per IP, registration per IP, reports per day, geocoding per user | config `app.rate-limit.*` |
| Input validation | Bean Validation on every request body/param; global handler returns one JSON error shape and never stack traces | `weakPasswordFailsValidation` |
| SQL injection | Only parameterised JPA/JDBC queries | code review |
| File uploads | 5 MB max, content checked by magic bytes (JPEG/PNG/PDF), random UUID object names, private bucket, served with `nosniff` through authorised endpoints only | `UnitTests.Uploads`, e2e |
| Payments | Amount always from the database; PAID only after HMAC signature (checkout) or signed webhook; constant-time comparison; idempotent; live keys refused unless `RAZORPAY_ALLOW_LIVE=true`; no card data stored | `UnitTests.RazorpaySignatures`, e2e |
| Overbooking | Conditional atomic seat update + row lock + `CHECK (seats_available >= 0)` | `concurrentAcceptsCannotOverbook` |
| Duplicate requests | Partial unique index on active (trip, passenger) bookings | `fullBookingLifecycle` |
| WebSocket | JWT required on STOMP CONNECT; subscribe only to own `/user/queue/*`; send only to `/app/chat/{booking}` with participant check | e2e |
| CORS | Explicit allow-list (`CARPOOL_CORS_ORIGINS`), no credentials | e2e preflight check |
| Secrets | Environment variables / git-ignored `.env`; JWT secret length enforced at start-up | `.gitignore`, `JwtConfig` |
| Verification honesty | "Verified" badges come only from admin-approved records; licence expiry re-checked | e2e |
| Audit | Admin actions and key events in `audit_logs` | `suspendedUserIsLockedOutImmediately` |

## Known limitations / before production

1. **Turn off dev conveniences:** `CARPOOL_OTP_PROVIDER=firebase`, `CARPOOL_API_DOCS_ENABLED=false`.
2. **HTTPS everywhere** (reverse proxy such as Nginx/Caddy). If a proxy is used, enable
   `server.forward-headers-strategy=framework` so rate limits see the real client IP.
3. **Self-host OSRM and Nominatim** (or use paid providers); the public servers are for development.
4. **WebSocket scaling:** the in-memory STOMP broker supports a single backend instance; use a broker relay for several.
5. **Admin dashboard tokens** are in `sessionStorage` (cleared when the tab closes). Serve the dashboard
   with a strict Content-Security-Policy; consider admin 2FA.
6. **Women-only rides** are limited to women whose photo ID an admin has approved (`women_verifications`).
   The server checks this for search, nearby, booking and trip creation, and a verified woman's gender is
   locked. The check is only as good as the admin's review of the ID, so train reviewers and set an ID-photo
   retention policy.
7. **Driver payouts** need Razorpay Route (business KYC); today payments are recorded passenger → platform.
8. Phone-number registration returns "already registered" (409) to give clear UX; password reset does
   not reveal whether a number exists.
9. The optional hardening `REVOKE CONNECT ON DATABASE dating_app FROM PUBLIC;` was not applied, because it changes the dating database.
