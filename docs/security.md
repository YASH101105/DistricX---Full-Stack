# Security boundary

Access tokens stay in browser memory. Refresh sessions use HttpOnly SameSite cookies with rotation, replay detection and database revocation. Roles are read from the database per request. Verified registration cannot choose a staff role. Initial super-admin setup requires local database-owner access; subsequent role changes are audited and cannot demote the last super administrator.

Mutating requests require `X-DistrictX-Request: 1`. The application uses same-origin `/api/v1` requests without permissive CORS. Ownership and current roles constrain manager, customer, support and verifier operations. All prices, availability, discounts and gift balances are computed on the server.

Keep `.env`, verification/reset mail, local notification files, database backups and signing keys private. They are excluded from source packaging. Local HTTP sets `AUTH_SECURE_COOKIE=false`; HTTPS deployment must set it to true. Use a dedicated database role and private database networking.

Uploaded auditorium images require explicit rights confirmation, size/dimension checks and re-encoding. Files are attached to the owner's screen. QR identifiers contain no customer email and are authorized against assigned venues at scan time. The API checks booking status, time window and duplicate redemption atomically. Ticket endpoints are owner-only and no-store.

The free demo has no card collection, real charge, live payment callback or external SMS provider. Local outbox delivery does not imply email was sent. Production threat modelling, load/abuse testing and deployment review remain release requirements; the current tests are not a security certification.
