# Identity and sessions · M2

Start the stack from the repository root using the README. Visit /account and choose Create account. After registering, read the newest verify-*.txt file in .districtx-mail and paste its code into Verify email. Sign in to manage favourites, offers, category preference and active sessions. Password recovery follows the same flow using a reset-*.txt message. Local messages expire for authentication after 20 minutes. Remove old mailbox files when you finish testing.

## Configuration

| Variable | Use |
|---|---|
| AUTH_KEY | Base64 encoding of at least 32 random bytes. Keep it stable across application restarts. Rotating it invalidates existing tokens. |
| AUTH_DEV_MAIL_DIR | Private local development mailbox outside static assets. The initializer selects .districtx-mail. Leave empty to use SMTP. |
| AUTH_SECURE_COOKIE | Defaults to true. The initializer selects false for local HTTP. Use true on HTTPS. |
| AUTH_MAIL_FROM, SPRING_MAIL_HOST, SPRING_MAIL_PORT | Sender and host of your own free SMTP server. Supply SPRING_MAIL_USERNAME and SPRING_MAIL_PASSWORD if required and configure TLS for network delivery. |
| GOOGLE_CLIENT_ID, VITE_GOOGLE_CLIENT_ID | Optional matching Google web client IDs. Supply the Vite variable when starting or building the frontend. Register the exact frontend origin. Leaving these blank keeps Google disabled and the UI entirely local. |

The optional Google path validates the Google signature, issuer, audience, expiry and verified email. It accepts Gmail or Google Workspace addresses, identifies returning customers by Google's subject, and declines automatic linking to existing local accounts. A Google-only customer can establish a password through verified email recovery before password-confirmed deletion.

## HTTP contract

All paths below start at /api/v1. Mutations require X-DistrictX-Request: 1. Browser clients use a same-origin proxy. Send JSON bodies and Authorization: Bearer with the access token for account endpoints. Public recovery requests return a generic 202. A code can be consumed once.

| Method and path | Body or result |
|---|---|
| POST /auth/register | email, password, displayName. Creates an unverified CUSTOMER. |
| POST /auth/verify · POST /auth/resend | token to verify, or email to resend |
| POST /auth/login · POST /auth/google | email and password, or credential. Returns accessToken and sets refresh cookie. |
| POST /auth/forgot · POST /auth/reset | email to request, then token and password to complete |
| POST /auth/refresh · POST /auth/logout | Uses HttpOnly refresh cookie. Refresh rotates it. Logout revokes its session. |
| GET /me · PUT /me | Read account or replace displayName, category, marketing and favouriteCities. Category may be null. |
| GET /me/sessions · DELETE /me/sessions/{id} | List active sessions or revoke one owned by the caller |
| DELETE /me | Requires current password. Removes the account and associated identity records. |
| GET /admin/access | Checks ADMIN or SUPER_ADMIN access. Returns 403 for authenticated customers. |

## Database and authorization

V3 owns account, app_role, login_session, account_challenge, favourite_city and auth_throttle. Each account has one operational role. Public registration always assigns CUSTOMER. Role names and capability identifiers for all nine roles are defined in V3. The security filter resolves current authorities from PostgreSQL on each authenticated request. Staff provisioning currently requires an authorized database operator. Ownership checks for future booking resources belong in their respective feature services.

Access JWTs last ten minutes. The signed refresh JWT is scoped to /api/v1/auth in an HttpOnly, SameSite=Strict cookie. Sessions have a fixed fourteen-day lifetime. Rotation takes a PostgreSQL row lock and stores only the new digest. Reuse of an older signed refresh token revokes that family. Browser tabs coordinate refresh using Web Locks when available. Password reset revokes every session under the account lock. Access-token validation consults the session row, so revocation takes effect on the next request.

BCrypt cost is 12. New passwords need at least 12 characters and fit BCrypt's 72-byte limit. Verification and recovery store only SHA-256 digests of random 256-bit codes in PostgreSQL. Rate limits use atomic, expiring database counters keyed by normalized email and socket peer. Deployment behind a reverse proxy must account for shared peer limits. Throttling limits sign-in attempts including successful ones in the current ten-minute window.

## Reproduce the tests

Run from the repository root with PostgreSQL 17 available and the JDK 25 environment selected. The local database role must be able to create a disposable database. The test runner accepts PGHOST, PGPORT, PGUSER and PGPASSWORD.

```sh
mvn -f backend/pom.xml verify
python3 scripts/test_identity.py
(cd frontend && npm ci && npm run build)
```

The Python standard-library suite starts a separate backend on loopback, migrates a fresh database, checks live HTTP behaviour, then removes its own test database. It exercises ownership, role changes, code reuse, refresh replay, login throttling, transactional profile updates, password reset and account deletion. Google credentials and external email delivery are optional integration checks.
