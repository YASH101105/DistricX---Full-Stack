# Architecture

DistrictX is a modular Spring MVC application with a React client and PostgreSQL as the inventory and booking authority. A same-origin proxy serves `/api/v1`; Vite does this in development and Nginx in the optional complete container stack.

```mermaid
flowchart LR
 Browser[React browser] --> Proxy[Vite or Nginx]
 Proxy --> API[Spring MVC / Java 25]
 API --> DB[(PostgreSQL 17)]
 API --> Mail[Private verification mail files]
 DB --> Worker[Notification outbox worker]
 Worker --> Sink[Private notification files]
 DB --> Revisions[Inventory revisions]
 Revisions --> SSE[SSE + polling fallback]
 SSE --> Browser
 Redis[Optional local Redis hints] --> SSE
```

Feature packages own identity, discovery, cinema, events, activities, reservations, booking, tickets, notifications and operations. Flyway applies append-only migrations; no schema creation is delegated to Hibernate.

```mermaid
sequenceDiagram
 participant U as Customer
 participant A as API
 participant D as PostgreSQL
 U->>A: Reserve inventory + idempotency key
 A->>D: Lock, expire stale holds, check availability
 D-->>A: Atomic hold and price snapshot
 A-->>U: Hold ID and server expiry
 U->>A: Review demo total
 A->>D: Recheck owner, expiry, coupon and gift credit
 U->>A: Confirm simulated checkout + key
 A->>D: Confirm booking, allocate inventory, issue QR, queue notice
 D-->>A: Commit all changes together
 A-->>U: Demo booking and ticket
```

```mermaid
sequenceDiagram
 participant U as Customer
 participant A as API
 participant D as PostgreSQL
 U->>A: Cancel owned future booking
 A->>D: Lock and check cancellation/redemption
 A->>D: Cancel, release inventory, restore demo gift credit
 A->>D: Record unique simulated refund and queue notice
 A-->>U: Cancelled booking
```

A short global PostgreSQL advisory transaction lock simplifies cross-process hold and checkout correctness. It intentionally limits write throughput; no large-scale capacity is claimed. Redis is an optional notification hint, never a lock or the source of truth. SSE is bounded and clients also refresh on heartbeats and a polling fallback.

## Integration boundary

Only DEMO checkout is implemented: all money and admission are simulated. NATIVE means future verified manager publishing for real venues; PARTNER means a future authorized external inventory/booking adapter. Neither commercial mode is enabled. Event/activity hold creation and checkout reject non-DEMO listings, including a mode change after a hold was created. Cinema inventory has no commercial mode and remains demo-only. The public cinema directory and its source/expiry-aware galleries remain separate from demo inventory. No scraping or payment success callback can manufacture real admission.

The outbox currently delivers to local files and in-app notices. External delivery and optional Kafka are extension points, not deployed integrations.
