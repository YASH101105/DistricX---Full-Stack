# Event inventory · Milestone 5

Open an event from discovery, choose a session, then select a tier and quantity. PostgreSQL supplies the sale status, current price and remaining capacity. The total is an estimate. The ticket selection stays in the browser until the booking engine milestone.

V6 separates the organizer, published programme, dated session and admission tiers. Each tier belongs to one session and tracks its own capacity and allocations. An early-bird deadline changes the price according to database time. Sales opening, closing, cancellation and exhaustion also use the database view. Cancelling one occurrence leaves the other dates available. A six-hour job extends the two recurring seeded programmes across ten cities. Organizer-created demo events have their own dates and are published atomically with their tiers.

## API

All paths below start with /api/v1. Management endpoints require an account provisioned as EVENT_ORGANIZER, bearer authentication, and the project's mutation header. The service binds organizer ownership to the authenticated account.

| Method and path | Purpose |
|---|---|
| GET /events/listings/{id} | Read host, rules, age minimum and event dates. |
| GET /events/sessions/{id}/tiers | Read tier labels, prices, deadlines, quantities and sale status. |
| GET /event-management/venues | List venues available for demo publication. |
| POST /event-management/events | Publish a demo programme, dated session and ticket tiers. |
| GET /event-management/sessions | List the caller's sessions. |
| PUT /event-management/tiers/{id}/capacity | Set capacity on an owned, open or upcoming session. Existing allocations are a lower bound. |
| POST /event-management/sessions/{id}/cancel | Cancel an owned session and remove that occurrence from discovery. |

The publication body takes title, genre, description, language, venueId, rules, minimumAge, startsAt, endsAt, opensAt, closesAt and tiers. Supply ISO instants. Each tier needs label, price in INR and capacity. Optional earlyPrice and earlyUntil must appear together. Free admission uses a zero price. scripts/test_events.py contains an executable example.

## Verification

With JDK 25 selected and the local PostgreSQL test role configured, run from the project root:

```sh
mvn -f backend/pom.xml verify
python3 -B scripts/test_events.py
python3 -B scripts/test_cinema.py
python3 -B scripts/test_identity.py
(cd frontend && npm ci && npm run build)
```

With both applications running, run python3 scripts/test_discovery.py and ./scripts/smoke.sh. The event suite checks ownership with two organizers, price transitions at the early-bird deadline, free and exhausted tiers, capacity limits, visibility after cancellation and repeatable demo seeding. Organizer management is API-based at this milestone. Seat-specific event allocations, waitlists, holds and ticket issuance require subsequent work.
