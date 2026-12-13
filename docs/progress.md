# Milestone 1 review checkpoint · 6 December 2026

## Delivered

Initialized the Git repository on main. Added the Java 25 backend, versioned database health API, Actuator, Flyway schema and ten seed cities. Added a React/TypeScript production build with a local API proxy, accessible connection status and retry control. Implemented environment-based settings, a five-connection pool and an optional Compose database.

The README contains exact start, build, smoke-test and database-inspection commands. The repository guide identifies the files for each component. docs/architecture.md and docs/database.md separate the current schema from the proposed booking design. AGENTS.md records the free-only requirement.

## Verification

| Check | Observed result |
|---|---|
| Toolchain | ARM64 JDK 25.0.5.1 explicitly selected, Maven 3.9.16, Node 24.19.0, npm 11.17.0, Git 2.54.0, PostgreSQL 17.11 |
| Backend | Maven verify produced the executable JAR. Both JUnit 5 health tests passed, covering a successful query and a database failure |
| PostgreSQL | Native server migrated a fresh, uniquely named verification database. Both Flyway records successful. Ten cities persisted |
| Frontend | Clean npm ci, TypeScript check and Vite production build succeeded |
| Integration | Production frontend preview proxied the versioned health request. Smoke script passed API, Actuator, proxy and HTML checks |
| Browser | Rendered connected status and rechecked successfully using the button. Actual screenshot saved in docs/status.jpg |
| Docker | CLI 29.10.1 and Compose 5.8.1 present. Compose configuration validated. Container startup remains untested because the daemon was offline |

## Decisions and limits

The application is a modular monolith so inventory and booking can share a database transaction later. Flyway owns schema evolution and the database owns persistence. PostgreSQL is the only required infrastructure. M1 installs dependencies used by its executable features. Further libraries join when their features arrive. Initial status styling uses local CSS.

An initial npm cache contained incomplete platform metadata. A fresh registry install supplied the ARM64 dependency and produced the final lockfile. An isolated PostgreSQL cluster could not initialize shared memory under the sandbox. Verification used a dedicated database on the running native server. Public licensing awaits the owner's selection.

## Interview notes

- A readiness endpoint can catch a broken database connection even when the JVM process is alive. The frontend checks this through the same proxy used for future API calls.
- A foreign key prevents a venue from referencing an unknown city. A unique city slug gives routes a stable identifier.
- Flyway versions and checksums tie the schema to source control. Restarting the API validates the migrations already applied.
- A unit test can reproduce database failure without stopping a server. The smoke test covers the actual browser-server-database wiring.

## Handoff

Suggested commit: `feat: initialize verified DistrictX full-stack foundation`

Next is M2, covering authentication, authorization, refresh sessions and user management. Booking, payments, ticketing, dashboards and public deployment remain future work. Stop here for owner review.

# Milestone 2 review checkpoint · 6 December 2026

## Delivered

Verified customer registration, BCrypt passwords, email verification and resend, recovery, JWT access and rotating refresh sessions, replay revocation, logout, active session management, password-confirmed account deletion, favourite cities, category and marketing preferences. Added nine persisted roles and a server-side administrator access check. The /account page connects these workflows to the running API. All standard flows use local software. Optional SMTP and Google identity paths are configurable.

## Changes and decisions

The auth package contains the HTTP controller, transactional account logic, token handling, security filter chain, database rate limiter, private development mailbox and optional Google verifier. V3 adds identity tables, constraints and indexes. Account.tsx, accountClient.ts and GoogleSignIn.tsx add browser flows. scripts/init-env.sh generates private local settings. scripts/test_identity.py runs the disposable PostgreSQL integration suite. The identity guide documents endpoints, roles, environment variables and commands.

A session lookup on each authenticated request makes logout, role changes and password recovery immediately effective. Refresh row locks serialize competing requests. An old refresh digest presented with a valid signature signals replay and revokes the session. Password reset and all-session revocation share one transaction. The frontend keeps access tokens in memory and coordinates refresh across browser tabs that support Web Locks.

## Evidence

- Maven verify packaged the Java 25 backend. Four JUnit tests passed.
- The HTTP integration suite passed using a fresh native PostgreSQL 17 database. Coverage includes duplicate registration, invalid and reused codes, unknown fields, customer and admin access, cross-user session ownership, profile rollback, simultaneous refresh, reuse detection, reset, logout, deletion and throttling.
- Frontend TypeScript and Vite production build passed. The HTTP smoke check passed for the backend, database and frontend proxy.
- Browser registration, local email verification, sign-in and saving Delhi as a favourite city succeeded. Screenshot in account.jpg.
- Docker is optional. Live Google credentials and external SMTP delivery were untested. Local delivery was tested. Google-only users can set a password through recovery before deleting their account. Domain-specific business permissions will be exercised as their endpoints arrive.

## Run and review

Follow the README database setup, then run these commands in the repository root with JDK 25 selected:

```sh
./scripts/init-env.sh
set -a
. ./.env
set +a
mvn -f backend/pom.xml verify
python3 scripts/test_identity.py
java -Xmx256m -jar backend/target/districtx-api-0.1.0.jar
```

In a second terminal run `cd frontend && npm ci && npm run build && npm run dev`. Open /account. The integration suite requires a local test role with database creation privileges.

Suggested commit: `feat: add verified customer accounts and revocable JWT sessions`

Next is M3, cities, venues, categories, discovery and search. Stop at this checkpoint for review.

# Milestone 3 review checkpoint · 6 December 2026

Implemented city and category navigation, search suggestions, recent searches, weekly discovery listings, venue and organizer matching, date/price/language/distance filters, sorting, pagination, detail dialogs and locally bundled photography. The homepage, account header and status header use DistrictX branding. AGENTS.md records the District-inspired visual direction for subsequent milestones.

Added V4__discovery_catalog.sql, the discovery/Catalog controller, Discovery.tsx, discovery.css, photo assets, docs/discovery.md and scripts/test_discovery.py. Updated route selection, security rules, package lock, project guides and account navigation. Read-only discovery is public. Identity routes keep their existing security boundaries.

The database separates an experience from its city-specific listing. An experience holds the shared description and search index. A listing supplies the venue, local schedule and price. Stable ordering by a primary sort key plus listing ID makes page boundaries repeatable for unchanged data. These are useful interview examples of normalization, index selection and deterministic pagination.

Maven verify passed all four JUnit tests. The native PostgreSQL identity regression suite, discovery HTTP checks and live smoke script passed. The TypeScript and production builds succeeded. In-browser checks covered a 390-pixel phone layout, desktop layout, city switching, category filtering and a movie detail dialog. The mobile and desktop screenshots are in docs/.

Run the README startup commands, then run `python3 scripts/test_discovery.py` and `./scripts/smoke.sh`. The eight programmes repeat across cities as demo seed data. Ticket inventory, personalised history and real-world bookings belong to later milestones.

Suggested commit: `feat: add city-based discovery and DistrictX visual theme`

Next is M4, movie metadata, cinema screens, seats and showtimes.

# Milestone 4 review checkpoint · 7 December 2026

Delivered demo film metadata and credits, two cinemas per city, screens, physical seat layouts, materialised showtimes and per-show prices. The discovery page now reads scheduled movie times. A user can choose a date and cinema, inspect accessible and unavailable seats, select seats and see the combined price. Authorized cinema managers can create shows on their own screens via the API.

Added Flyway V5, CinemaApi, SchedulingApi, MovieProgramme.tsx, cinema styles in discovery.css, scripts/test_cinema.py and docs/cinema.md. Updated Catalog, Security, the identity principal visibility, discovery detail routing and the integration-test harness.

PostgreSQL enforces screen-time exclusivity and snapshots inventory with each show insert. This protects the schedule when two manager requests arrive together. The seat preview remains local to the browser until a later booking transaction explicitly acquires a hold.

Maven verify passed four JUnit tests. The cinema suite passed on a fresh PostgreSQL database, including one accepted and one conflicting simultaneous request, adjacent showtimes, disabled seats, pricing, manager ownership and repeatable programme generation. Existing identity, discovery and HTTP smoke checks passed. TypeScript and Vite built successfully. Browser verification selected standard A2 at ₹249 and premium C1 at ₹324 and displayed ₹573.

Exact commands and the API contract are in docs/cinema.md. Booking holds and checkout are deferred. The manager scheduling UI is part of the business dashboard milestone. The updated local review backend uses a new signing key, so an earlier preview session may need to sign in again.

Suggested commit: `feat: add cinema schedules and per-show seat previews`

Next is M5, events, organizers and ticket inventory.

# Milestone 5 review checkpoint · 7 December 2026

Delivered a near-black visual theme with charcoal surfaces, violet selections and individually colored category icons inspired by the supplied mobile references. Applied shared colors to discovery, dialogs, account forms, the status page and cinema seating. The seat estimate now breaks down selected tickets by tier.

Added V6__event_inventory.sql, Events.java, OrganizerApi.java, EventProgramme.tsx, scripts/test_events.py and docs/events.md. Updated discovery queries, security rules, theme styles, cinema price summaries, frontend integration and the persistent visual direction in AGENTS.md. The seeded organizer runs two recurring event programmes. Provisioned organizers can publish, set capacity and cancel their own demo sessions via the API.

Each performance owns a separate inventory per tier. A PostgreSQL view calculates effective prices, remaining inventory and sales status using database time. Publication runs in one transaction. Capacity updates lock the owning session and reject values below existing allocations.

The Java backend and frontend production build passed. Four JUnit tests passed. The PostgreSQL event, identity, cinema and discovery suites and the HTTP smoke check passed. The browser showed two ₹699 general-admission tickets totalling ₹1,398 and a ₹573 cinema estimate for standard A2 and premium C1. See docs/events.md for exact run commands.

This checkpoint supports admission-tier estimates. Event waitlists, reserved-seat assignment, expiring holds, payment and ticket issuance remain pending. No paid service or real payment was introduced.

Suggested commit: `feat: add event inventory and dark DistrictX theme`

Next is M6, the concurrency-safe reservation engine for cinema seats and event tickets.

## Mobile discovery layout update

The homepage now places a two-row category grid before the featured carousel, followed by a horizontal cinema poster section on phones. The eight shortcuts use supported DistrictX catalogue categories and search terms. The frontend production build passed. The source distribution covers milestones 1–5; reservation holds and checkout remain future work.

# Milestone 6 and cinema-reference extension · 10 December 2026

Implemented authenticated, idempotent cinema/event holds, expiry and release, server-priced totals, ownership checks, history, concurrency protection and browser restoration. Added the video-inspired interactive 3D auditorium with a seat-map toggle, selected-seat camera, overview, drag/keyboard navigation and shared inventory. Added eight sourced Greater Noida venue entries, neighbourhood search, and explicit unavailable labels for missing real schedules/photos/tours. Added owner-scoped auditorium image upload, gallery and equirectangular panorama viewer. This extension uses migration V8; it is not completion of milestone 8 (dining).

Files: reservation/Reservations.java, Flyway V7/V8, cinema/DirectoryApi.java and AuditoriumMedia.java; Cinema360, ReservationPanel, CinemaDirectory, AuditoriumGallery, Panorama, CinemaMediaManager and their styles; MovieProgramme, EventProgramme, Discovery, Account, main and accountClient integration; reservation/media integration scripts; reservations.md and cinema-media.md. Mockito uses its subclass mock maker for these tests so JDK agent attachment is unnecessary. No released migration was changed.

Verification: Maven verify passed four JUnit tests. PostgreSQL reservation, media and cinema suites passed; identity regression and HTTP/API/proxy smoke checks passed. TypeScript and Vite production build passed. Three.js is lazy-loaded; Vite reports its approximately 527 kB minified shared module as a bundle-size warning. Browser verification covered the phone preview, camera movement, actual hold and release, hold restoration, directory search, screen names alongside showtimes, and panorama rendering/keyboard movement with a temporary synthetic fixture that was removed after checking.

Architecture: PostgreSQL provides one transaction for availability, price and reservation. A global advisory lock deliberately trades throughput for simple cross-instance correctness at this checkpoint. Media is owned by a screen, validated before decoding and re-encoded; public venue records never become demo seat inventory. See feature documents for exact run commands, API contracts and limits.

Interview concepts: an idempotency key makes retrying a request safe; a transaction rolls back a partial group of seats; database locks make competing users take turns; source dates explain freshness; a 360° image is a fixed viewpoint, unlike a navigable 3D model.

Suggested commit: `feat: add safe reservation holds and immersive cinema previews`

Next: M7 real-time availability and optional local Redis, plus the owner's requested real-listing source work. Live mall inventory, verified auditorium assets, payment and ticket issuance remain unavailable. Continue within the owner's authorized work window; keep the local side-panel preview open.

# Major-city coverage correction · 10 December 2026

Expanded from 10 selectable cities to 20 and from eight directory entries in Greater Noida to 46 public cinema entries across all 20 cities. Added Chennai, Ahmedabad, Jaipur, Chandigarh, Kochi, Indore, Surat, Bhopal, Nagpur and Coimbatore; retained Delhi, Noida, Greater Noida, Gurugram, Mumbai, Bengaluru, Hyderabad, Pune, Kolkata and Lucknow. V10 appends sourced venue facts with review dates. Each new city has two curated entries; this is an initial directory, not exhaustive coverage. Public BookMyShow city directories are linked per record. No images or live schedules were imported.

Removed Greater Noida-only homepage directory gating, made neighbourhood search generic, and extended account city preferences. All 20 cities and 46 entries passed HTTP checks through the frontend proxy. Maven verify and TypeScript/Vite production builds passed; reservation concurrency/regression passed on a disposable PostgreSQL database. Browser check confirmed all city options and Chennai's two sourced venues. Restarted the preview to clear stale development transforms.

M7 remains in progress: V9 adds database inventory revisions, SSE refresh notifications and an optional Redis bridge (disabled by default). PostgreSQL remains authoritative. Redis-enabled outage/recovery and multi-instance verification are still outstanding; this checkpoint does not claim live partner cinema inventory. The 10-second browser refresh remains available. Test harness now bounds graceful shutdown to two seconds for streaming tests.

# Sequential completion work · 10 December 2026

The owner authorized continuing through the missing modules and then pushing the completed/tested source to the existing public repository YASH101105/DistricX---Full-Stack. Destination and push permission were confirmed through the GitHub connector. No push has occurred yet; release packaging remains pending.

Verified the gallery extension with isolated PostgreSQL fixtures: two shows mapped to Audi 1 and three to Audi 2, stale schedules hidden, cross-cinema foreign keys enforced. The two local licensed Chennai photos are mall exterior / cinema lobby, not numbered auditorium photos. V11 and gallery UI still need the final browser pass.

Realtime: Redis-disabled SSE inventory tests and optional Redis cross-publisher, outage, health and recovery tests passed. Heartbeats now also invalidate the browser query, and Redis health cannot make the core booking service unavailable. The PostgreSQL transaction remains the inventory authority.

V12 adds dining table and sports court resources, menus, capacities, opening hours, date/time slots, reservation pricing per resource, and ownership-scoped management APIs. The frontend integrates both categories with the hold engine. PostgreSQL exclusion constraints prevent overlapping resource schedules. Activity integration tests passed guest limits, concurrent exclusive holds, price snapshots, retry, expiry, cancellation and manager isolation. This is the functional core; rich restaurant profiles, broad sport-specific publishing and configurable operating policies remain enhancements.

V13 adds confirmed bookings, server-priced simulated checkout, WELCOME10 coupon, an idempotent free demo gift card, payment attempts, cancellation, simulated refunds and in-app notifications. Four-category checkout tests passed concurrent idempotency, failure/retry, ownership, expired hold rejection, persistent confirmed allocation, gift restoration and account-deletion guard. No card data, paid provider, real money or commercial booking capability was introduced.

V14 adds group demo tickets, QR SVG and PDF generation, assigned-verifier scope, scan audit, single-use admission, and a durable notification outbox with a private local file sink. Ticket tests passed PDF generation, owner isolation, concurrent scan uniqueness, cancellation and operator compensation. ZXing 3.5.4 and PDFBox 3.0.7 use Apache-licensed local libraries. PDF output was rendered for visual review. Native font rendering currently substitutes unsupported non-ASCII characters; Unicode typography remains a known limitation.

V15 adds operations audit, support cases and verified-booking reviews. V16 adds cinema cancellation and compensating refunds. Business and admin/support screens are implemented and build successfully; final ownership and browser verification is still in progress. All recent frontend builds preserve the dark charcoal/violet theme and report the existing lazy Three.js bundle-size warning. Public deployment, partner inventory integration, and the final GitHub push have not occurred.

# Verification and release preparation · 11 December 2026

Ten feature groups beyond the earlier hold/preview checkpoint are implemented with HTTP integration coverage: realtime updates, dining bookings, sports bookings, simulated checkout, cancellation/refunds, tickets/admission, notifications/outbox, business workspaces, admin/support/reviews, and source-aware cinema galleries. This is a feature-group count, not a claim that every item of the original 19-milestone commercial roadmap is complete.

Added manager profile, facilities, informational policy, opening hours and dining menu controls. V17 ensures generated demo slots respect the configured hours. Existing future slots prevent conflicting hour changes. Added first-admin bootstrap with an existing-admin guard, private PostgreSQL backup tooling, and restore verification against a new disposable database. Preserved dark/violet UI tokens. Improved PDF receipt punctuation and bounded long text; full Unicode font coverage is still a limitation.

Validation: `mvn -o -Dmaven.repo.local=<local cache> -ntp -B -f backend/pom.xml verify` passed four JUnit tests. `npm run build` passed TypeScript and Vite (existing lazy Three.js warning). `REDIS_SERVER=<local executable> python3 scripts/test_all.py` passed all 12 HTTP suites on PostgreSQL 17. The additional `python3 scripts/test_operations.py` run passed bootstrap, duplicate-bootstrap denial, private backup permissions, overwrite refusal and actual restore. `scripts/smoke.sh` passed API/database/Actuator/frontend-proxy health at local ports 18103/14176. Rendered the generated ticket with PDFBox and visually inspected it: no overlap, readable disclaimer, correct multiplication punctuation and QR.

Added backend/frontend runtime Dockerfiles, local-only full Compose stack, Nginx same-origin/SSE proxy and public-only GitHub Actions verification. `docker compose -f compose.full.yml config --quiet` passed with placeholder validation credentials. Docker's daemon is not running; container startup is unverified. CI has not run remotely. Current browser control reported an unavailable host and the native browser fallback timed out; final browser/accessibility review remains unverified. The running preview URL is http://127.0.0.1:14176.

Updated README and architecture/API/database/security/testing/deployment/backup documentation. No public deployment, real payment or paid resource was created.

## Remaining release and production work

- Complete final browser/customer/manager visual checks when browser control is available; add repeatable browser E2E coverage.
- Run the container stack and GitHub CI; load benchmarks remain unmeasured; see the 12 December checkpoint for two-instance correctness verification.
- NATIVE/PARTNER commercial adapters, verified publishing rights, live partner schedules, provider reconciliation and actual payment/payouts are not connected. Free public venue facts do not supply this inventory.
- External mail/SMS/push and optional Kafka are not connected; the free local notification sink works.
- Broader original-roadmap enhancements (waitlists, personalized recommendations, richer offers/settlement reporting and production monitoring) are not claimed complete.
- Source ZIP is regenerated at this checkpoint. Source publication is separately authorized; do not represent the project as production-ready.

# Distributed booking correctness · 12 December 2026

Added `scripts/test_multi_instance.py` to the aggregate test runner. It launches two independent Java processes against a disposable PostgreSQL database with a shared ephemeral signing key and Redis disabled. Concurrent holds across cinema seats, event admissions, dining tables and sports courts produce exactly one winner. Cross-instance checkout and cancellation retries produce one booking/payment attempt and one refund. Restarting the second process preserves confirmed cinema inventory; cancellation there releases inventory for the first process. This is a functional correctness test, not a throughput benchmark.

Closed a booking-mode boundary gap: event/activity hold creation now requires a DEMO listing, and checkout rechecks the listing mode. Tests change fixtures to NATIVE and PARTNER both before reservation and after a hold; each unsupported path returns 409 without creating a booking. Existing demo checkout remains valid. No commercial integration was enabled.

Verification: Maven verify passed four JUnit tests; expanded checkout/ticket/outbox integration and the two-JVM suite passed against the updated JAR. Local API and Vite were restarted and the API/database/Actuator/proxy smoke check passed. The UI theme was unchanged. Browser inventory again reports its access host unavailable; final visual checks remain blocked. A Docker startup command was attempted, but container runtime verification was not completed. The owner subsequently requested native operation without Docker; PostgreSQL 17, Java and Vite were verified directly.

## Source publication requested · 12 December 2026

The owner explicitly requested pushing the current project to `YASH101105/DistricX---Full-Stack`. The existing main branch contains the repository-title README only; retain that initial commit as the parent of this source import. Pre-publication checks excluded local environments, signing keys, private mail, database backups, generated dependencies and build artifacts. Native database/backend/frontend smoke checks passed. The latest two-instance and booking-mode integration checks passed; final browser review, container runtime and hosted CI are still unverified. Publishing this source does not deploy a public site or enable real payments.

# Native full-stack demo release · 13 December 2026

The first published revision cd41492 passed GitHub Actions, including packaged stack startup. The native preview uses PostgreSQL 17, Java 25 and Vite with no Docker process required.

Added saved experiences, account-specific recommendations, event availability alerts, booking filters and payment/refund history. Managers and administrators have daily and venue reports and CSV output. The admin health page shows delivery failures with an audited retry action. Managers can only see their own inventory even when a separate event shares their venue. V18 and V19 extend the database without changing released migrations.

The [native launcher](native-run.md) starts the frontend and API together. See [waitlists](waitlists.md), [recommendations](personalization.md), [reports](reports.md) and [testing](testing.md) for behavior and reproduction. The Nginx HTTPS template requires site-specific settings before deployment.

Verified Maven with four passing tests, TypeScript and Vite build, 15 standard PostgreSQL HTTP suites plus optional Redis, all eight desktop/mobile browser checks on the built frontend and development server, and the native health smoke check at API port 18103 and browser port 14176. Reviewed mobile discovery and booking screenshots and the desktop reports page. The read-only benchmark completed 100 requests and measured a 43.3 ms p95. The lazy Three.js module still triggers a size warning. See testing.md for the exact scope.

This is a free demo release. Twenty cities are selectable, ten have recurring demo inventory and the cinema directory contains 46 public entries. Only verified, current records can supply real auditorium and schedule details. No live partner inventory, real payments or payouts, external notification service, production hosting or hardware camera verification is claimed. The customized HTTPS template has not been tested on a public server.
