# Database design

## Applied in M1

V1 creates city and venue with a unique city slug, a venue-to-city foreign key, a city lookup index and paired, bounded geographic coordinates. V2 inserts the ten requested cities with IANA time zones. Flyway records progress and checksums in flyway_schema_history. Each later schema change gets a new version. Hibernate runs in validate mode.

```mermaid
erDiagram
  CITY ||--o{ VENUE : contains
  CITY { bigint id PK string slug UK string name string time_zone }
  VENUE { bigint id PK bigint city_id FK string name string street_address numeric latitude numeric longitude }
```

## Original relational roadmap (historical)

| Area | Relations and constraints to introduce |
|---|---|
| Access | users with unique normalized email, roles, permissions, user_roles, role_permissions and hashed refresh tokens grouped by session family |
| Catalog | venue-owned cinema screens and seats, movie metadata and showtimes, organizer-owned events and ticket categories, restaurant tables and sports courts |
| Supply | unique (showtime, seat) inventory rows, tier capacities, table and court availability; PostgreSQL exclusion constraints for overlapping active time ranges on a resource |
| Checkout | reservations and items, bookings and immutable item-price snapshots, unique (customer, idempotency_key), append-only booking status history |
| Money | payments, refunds, settlements, coupon and gift-card redemptions; unique provider order, payment and webhook IDs; currency plus numeric(14,2) amounts |
| Fulfilment | tickets with unique opaque identifiers, redemption timestamps and verification records; ticket cancellation tied to booking state |
| Operations | favourites, reviews, support tickets, notifications, audit logs, outbox events, partner mappings and reconciliation cursors |

Store instants as timestamptz and convert at display time using the venue's city zone. Adopt PostGIS with an indexed geography column when nearby search is implemented. Keep monetary arithmetic in Java BigDecimal.

## Original concurrency plan (historical)

Lock all requested inventory rows in stable ID order. Under those locks, reclaim expired holds using database time, verify availability and create every item in one transaction. Use a unique index as a second line of protection. The payment callback must lock the same reservation, verify the provider event and recheck expiry. A late successful charge enters the refund workflow. An outbox entry commits alongside the state change, allowing a worker to retry delivery after a crash. These guarantees require real concurrent database tests before checkout ships.

## Applied in M2

V3 implements the identity relations and constraints described in [identity and sessions](identity.md). A transaction locks the account during credential changes. Session refresh locks its individual session row. Challenge digests and normalized emails are unique, and deleting an account cascades to its private session, preference and challenge rows.

## Current schema through V19

V3 identity; V4 discovery; V5 cinema; V6 events; V7 reservations; V8 public cinema directory and owned media; V9 inventory revisions; V10 city expansion; V11 directory galleries and sourced shows; V12 activities; V13 demo checkout/refunds; V14 tickets/outbox; V15 operations/support/reviews; V16 cinema cancellation; V17 generated activity slots respect configured opening hours. V18 adds private event alerts and requires each notification to reference exactly one alert or booking. V19 adds private saved listings with a unique account and listing pair.

```mermaid
erDiagram
 ACCOUNT ||--o{ RESERVATION : owns
 RESERVATION ||--|{ RESERVATION_ITEM : snapshots
 RESERVATION ||--o| BOOKING : confirms
 BOOKING ||--|| DEMO_TICKET : issues
 BOOKING ||--o| DEMO_REFUND : refunds
 BOOKING |o--o{ BOOKING_NOTIFICATION : notifies
 EVENT_WAITLIST |o--o{ BOOKING_NOTIFICATION : alerts
 ACCOUNT ||--o{ EVENT_WAITLIST : subscribes
 ACCOUNT ||--o{ SAVED_LISTING : saves
 LISTING ||--o{ SAVED_LISTING : references
 BOOKING_NOTIFICATION ||--|| NOTIFICATION_OUTBOX : queues
 VENUE ||--o{ SCREEN : contains
 SCREEN ||--o{ MOVIE_SHOW : schedules
 MOVIE_SHOW ||--o{ SHOW_SEAT : inventories
 EVENT_SESSION ||--o{ ADMISSION_TIER : allocates
 ACTIVITY_VENUE ||--o{ BOOKABLE_RESOURCE : contains
 BOOKABLE_RESOURCE ||--o{ ACTIVITY_SLOT : schedules
```

Reservation items reference exactly one cinema seat, event tier or activity slot. PostgreSQL exclusion constraints reject overlapping screen/resource time windows. A global transaction advisory lock serializes reservation and checkout mutations; request keys and unique constraints preserve idempotency. Confirmed allocations remain occupied until cancellation; expiration releases only temporary holds. A unique refund per booking prevents duplicate compensation. Account deletion is blocked while an unfinished confirmed booking exists; preserved historical booking ownership may become null.

Prices use exact decimals. Activity pricing covers the whole table/court resource; quantity records guests/players. Tickets are one QR per booking group. Notification delivery is at-least-once; deterministic local filenames make retries idempotent. The public directory's auditorium and photo/show foreign keys prevent cross-cinema associations. Its inventory is separate from all demo sellable resources.
