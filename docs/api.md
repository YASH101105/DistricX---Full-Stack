# API overview

All application routes use `/api/v1`. The client sends `Authorization: Bearer <access token>` for authenticated reads and writes, and `X-DistrictX-Request: 1` for every mutation. Do not embed credentials in URLs. JSON uses explicit validated request fields; unknown properties are rejected. IDs are opaque to clients.

| Area | Principal routes | Access |
|---|---|---|
| Health | `GET /health`, `GET /actuator/health` (unversioned Actuator) | Public |
| Identity | `/auth/register`, `/auth/verify`, `/auth/login`, `/auth/refresh`, `/auth/forgot`, `/auth/reset`, `/me`, `/me/sessions` | Per identity contract |
| Discovery | `GET /discovery/options`, `/discovery/listings` | Public |
| Cinema | `/cinema/listings/{id}`, `/cinema/shows/{id}/seats` and show streams | Public reads |
| Directory | `GET /cinema/directory?city=slug`, `/cinema/directory/{id}/gallery` | Public source-labelled facts |
| Events | Programmes, session tiers and streams under `/events` | Public reads |
| Activities | `GET /activities/listings/{id}?date=YYYY-MM-DD`, `/activities/venues/{id}/reviews` | Public |
| Holds | `POST /me/reservations`, `GET/DELETE /me/reservations/{id}` | Owner |
| Checkout | `POST /me/checkout/quote`, `POST /me/checkout` | Owner; DEMO only |
| History | `GET /me/bookings`, `/me/bookings/{id}`, `/me/payments`, `/me/refunds` | Owner |
| Cancellation | `POST /me/bookings/{id}/cancel` | Owner; future unredeemed bookings |
| Tickets | `GET /me/bookings/{id}/ticket`, `.svg`, `.pdf` | Owner |
| Demo gift credit | `GET/POST /me/gift-card` | Owner; one free demo balance |
| Notices | `GET /me/notifications`, mark-read mutation | Owner |
| Customer support | `GET/POST /me/support`, `PUT /me/bookings/{id}/review` | Owner; completed booking for review |
| Manager workspaces | `/cinema-management`, `/event-management`, `/activity-management`, `/business/bookings` | Correct role and assigned ownership |
| Operations | `/admin/overview`, `/admin/users`, `/admin/assignments`, `/admin/audit`, `/admin/reviews`, `/support/cases` | Admin/super-admin or support scope |
| [Saved experiences](personalization.md) | `GET /me/favourites`, `GET/POST/DELETE /me/favourites/{id}`, `GET /me/recommendations?city=delhi` | Current customer |
| [Availability alerts](waitlists.md) | `GET/POST /me/event-waitlist`, `DELETE /me/event-waitlist/{id}` | Current customer |
| [Reports](reports.md) | `GET /business/reports`, `GET /admin/reports` | Assigned manager inventory or administrator |
| Local delivery | `GET /admin/health`, `GET /admin/outbox`, `POST /admin/outbox/{id}/retry` | Administrator |
| Admission | `POST /verification/scan` | Assigned ticket verifier |

Specific film/event route details remain in [cinema](cinema.md), [events](events.md), [reservations](reservations.md), [identity](identity.md) and [media](cinema-media.md). The controller DTOs are the exact executable contract.

## Activity management

`PUT /activity-management/venues/{id}/profile` accepts `cuisineOrSport`, `facilities`, `policy`, `opensAt`, `closesAt`, `priceForTwo`. Times are local venue times in `HH:mm` form. Closing must be later on the same day. Existing non-cancelled future slots must fit the new hours or the API returns 409. The policy field is informational; cancellation still follows the fixed demo rule.

`POST /activity-management/venues/{id}/menu` accepts `name`, `dietary`, `price`; only dining venues allow menus. `DELETE /activity-management/venues/{id}/menu/{item}` removes an item owned by that venue. Menu prices are informational and do not add food charges to table bookings.

## Checkout example

Quote: `{ "reservationId": "uuid", "coupon": "WELCOME10", "useGiftCard": false }`.

Checkout adds a unique UUID `key` and `simulateFailure` boolean. Server totals are authoritative. A successful repeat returns the existing booking. Reusing a key with different contents returns 409. The simulated failure branch records a failed attempt without confirming inventory. `POST /verification/scan` accepts `{ "code": "DX-DEMO:ticket-uuid" }`; only `ADMITTED` represents the first valid demo scan.
