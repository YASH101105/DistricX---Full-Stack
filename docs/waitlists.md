# Event ticket availability alerts

An authenticated customer can request an alert for a DEMO event ticket tier when fewer tickets remain than their requested quantity. The event page offers this option on sold-out tiers. The customer's My bookings page lists alert history and lets them stop active alerts. The charcoal/violet controls use the existing theme.

An alert is informational: it does not hold tickets, guarantee admission, establish queue priority, or reserve a price. The customer must return to the event and complete the normal inventory-checked reservation and simulated checkout. Everyone whose quantity threshold is met may receive an alert even when there are not enough tickets to serve all subscribers.

## API

All routes require a signed-in account and the normal `X-DistrictX-Request: 1` mutation header.

| Method and route | Behavior |
| --- | --- |
| `GET /api/v1/me/event-waitlist` | Latest 100 entries belonging to the current customer, including status and current public tier availability. Optional `sessionId` filters to one event session. |
| `POST /api/v1/me/event-waitlist` | Join with `{"tierId":123,"quantity":2}`. Returns `id`, `quantity`, and `status`. Quantity must be 1–10. |
| `DELETE /api/v1/me/event-waitlist/{id}` | Stop the customer's WAITING or NOTIFIED alert. Returns 204; repeating is safe. A different customer's entry returns 404. |

A repeated join for the same waiting tier and quantity returns the existing entry. Changing a waiting quantity requires leaving first. There may be at most 20 waiting alerts per account. Joining is rejected when the requested tickets are already available, sales have not opened or have ended, the session is cancelled, or the listing is not DEMO. NATIVE and PARTNER inventory remain unsupported.

## States and notification delivery

| Status | Meaning |
| --- | --- |
| `WAITING` | Subscribed; the requested quantity is not yet available. |
| `NOTIFIED` | Availability was observed and a notification was committed. Availability can change immediately afterwards. |
| `CLOSED` | Sales ended, the session was cancelled, or the listing stopped being DEMO. A closure notification is recorded. |
| `LEFT` | The customer stopped the alert; no future notification is sent for that entry. |

A two-second worker scans eligible entries in batches of 100. It shares reservation advisory lock `784219`, then changes alert status and inserts the in-app notification in one PostgreSQL transaction. The existing transactional outbox also writes a private local notification file. An availability alert is emitted once per entry; a later closure may generate a separate message. After another sold-out period the customer may create a new entry. No inventory rows are allocated by this feature.

Flyway V18 adds the subscription table and links alert notifications to an entry. A database check requires every notification to reference either a booking or a waitlist entry. The unique active subscription index and shared database lock protect concurrent joins and workers across application instances.

This uses PostgreSQL, Spring scheduling and the existing local file sink. There is no paid API, external email/SMS/push delivery, queue priority service, or commercial inventory integration. Polling and delivery are best effort while the local application is running; notifications persist across restarts. The list is bounded to the most recent 100 entries and does not yet offer pagination.

## Verification

After building the backend JAR, run `python3 scripts/test_waitlist.py` with the same native PostgreSQL and Java environment used by the other integration tests. It creates and removes an isolated database. Coverage includes authentication and ownership, quantity validation, unsupported modes, available-ticket rejection, concurrent idempotent joins, quantity thresholds, one notification per availability transition, local outbox delivery, no inventory reservation, leaving, resubscribing and session cancellation.
