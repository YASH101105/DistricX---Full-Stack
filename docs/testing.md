# Verification

Use Java 25, Maven, Node 24, Python 3, PostgreSQL 17 and PostgreSQL client tools. The integration harness creates random disposable databases, starts the packaged API on random localhost ports and removes its fixtures afterward. The PostgreSQL role needs CREATE DATABASE permission in a local test environment. Never point test scripts at a production superuser.

```sh
mvn -B -ntp -f backend/pom.xml verify
(cd frontend && npm ci && npm run build)
# PGHOST, PGPORT, PGUSER and PGPASSWORD select your local test server.
python3 scripts/test_all.py
# Optional Redis suite; use a local redis-server executable:
REDIS_SERVER=/path/to/redis-server python3 scripts/test_all.py
```

The sequential suite covers identity, cinema, events, holds, media, directory galleries, activities, SSE, checkout/tickets/outbox, operations, and discovery. Optional Redis checks cover external publisher hints, outage, database fallback, core health and reconnect. The additional `test_multi_instance.py` suite launches two independent JVMs sharing one PostgreSQL database with Redis disabled. It checks competing holds in all four categories, checkout/refund idempotency, restart durability and cross-instance release. This is correctness testing, not a distributed load benchmark.

On 11 December 2026, all 12 HTTP suites (including optional Redis) passed against native PostgreSQL. Four JUnit tests and the TypeScript/Vite build passed. Ownership checks include foreign bookings, venue media, management, support and verifier scope; concurrent tests cover seats, admission inventory, exclusive table/court slots, checkout retries and single-use scans. Venue profile tests cover public propagation, menu creation/removal, wrong-owner denial, invalid hours and conflicts with existing schedules.

```sh
API_URL=http://127.0.0.1:8080 WEB_URL=http://127.0.0.1:5173 ./scripts/smoke.sh
```

## Browser and release checks

Build both applications, then run the following from the project root.

```sh
(cd frontend && npx playwright install chromium)
python3 scripts/test_browser.py
# Check the development server instead of the built preview
DISTRICTX_TEST_DEV=1 python3 scripts/test_browser.py
python3 scripts/benchmark.py
```

On 13 December 2026 the Java build passed all four JUnit tests. TypeScript and Vite built successfully with a 526.54 kB lazy Three.js bundle warning. All 15 standard HTTP suites and the optional Redis suite passed on PostgreSQL 17. The added suites cover account-specific recommendations, sold-out event alerts, shared-venue manager isolation, reporting arithmetic, local notification failure and recovery.

All eight Playwright checks passed against the built frontend and again in development mode. Chromium ran four journeys at desktop and emulated Pixel 7 dimensions. The checks cover city persistence, directory gallery, filters and error recovery, registration and verification, saving and reopening a film, selecting a seat, displaying the 3D canvas, coupon checkout, QR and PDF tickets, refunds after reload, manager schedules, admin health, scoped reports and CSV export. They use a temporary local mailbox, test staff and disposable database. Emulation does not cover physical mobile hardware or camera scanning. The browser suite in CI uses the built frontend.

The local read-only discovery benchmark completed 100 requests across four workers at 191.3 requests/s. Median latency was 18.9 ms, p95 was 43.3 ms and the slowest request took 67.2 ms. This is one local sample with seeded data and concurrent test activity. It says nothing about peak booking throughput or hosting capacity.

The [first GitHub workflow](https://github.com/YASH101105/DistricX---Full-Stack/actions/runs/48870759037) passed all steps including packaged stack startup. See [workflow runs](https://github.com/YASH101105/DistricX---Full-Stack/actions) for later revisions.
