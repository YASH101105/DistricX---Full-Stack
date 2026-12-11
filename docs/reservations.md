# Reservations and 360° cinema preview

M6 supports authenticated five-minute holds for cinema seats and event admission. It does not issue tickets or take payment. PostgreSQL owns price, expiry and inventory.

## API

POST `/api/v1/me/reservations` accepts a UUID `key`, `seatIds`, `quantity`, and exactly one of `showId` or `tierId`. For cinema, supply 1–10 unique seats and quantity 1. For events, supply an empty seat list and quantity 1–10. Repeating the same key and payload returns the same reservation. Reusing a key for another payload returns 409. At most three active reservations are allowed per account.

GET `/api/v1/me/reservations/{id}` reads an owned hold. DELETE releases it. Both reject another account's ID with 404. Responses contain database-calculated `total`, `expires_at`, `server_time`, status and items. The browser uses server time for the countdown and stores only the hold ID in session storage to restore a reopened show.

V7 adds reservation, item and history tables. A transaction-scoped PostgreSQL advisory lock serializes reservation operations across application instances. This is intentionally simple and safe for the local demonstration; it limits throughput and is not a claim of production-scale performance. Cinema shows and event sessions are locked, prices are copied from authoritative inventory, and a failed selection rolls the whole transaction back. Database triggers release inventory on expiry, cancellation and account deletion. Cleanup runs once a second and also before hold operations. Show start and event sale close cap the hold lifetime.

## Preview

Choose a movie, showtime and seats, then select **Preview 360°**. The procedural auditorium transitions from an overview to the selected seat. Drag or use arrow keys to look around; scroll or +/- to zoom. Overview allows selecting seats directly. The seat map remains the keyboard-accessible alternative. Reduced-motion preferences skip camera travel. WebGL failure leaves the seat map available.

The renderer uses Three.js 0.187.0 (MIT) and local geometry/artwork. It is lazy-loaded and makes no paid API requests. This is an illustrative auditorium, not an actual scan or an exact recreation of the reference video. The screen's physical seat data and price selections are shared with the booking UI.

## Verification

```sh
mvn -f backend/pom.xml verify
python3 -B scripts/test_reservations.py
(cd frontend && npm ci && npm run build)
```

The disposable PostgreSQL suite covers competing requests, all-or-nothing seat acquisition, owner isolation, idempotency, event capacity, expiry/history, release, organizer cancellation and account deletion. Browser checks covered C5+C6 at ₹648, sign-in handling, successful hold, countdown, restoration and release, plus drag camera movement, overview and the 390px mobile layout.

Payment, confirmed bookings, refunds and tickets remain later milestones. Public inventory currently refreshes periodically; real-time transport belongs to M7.
