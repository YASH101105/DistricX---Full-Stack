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

The new GitHub workflow builds, runs HTTP suites, and attempts a container smoke test on standard public-repository runners. The workflow has not yet run on GitHub. Container configuration validation passed locally; full local container startup is not yet verified. No load benchmark or hardware camera check is claimed. Earlier browser checks are recorded in progress.md; the latest full visual pass is blocked by unavailable browser controls. The generated PDF ticket was rendered with PDFBox and visually inspected after the punctuation/layout fix. First-admin bootstrap and actual private backup restoration also passed. The lazy Three.js module still produces an approximately 527 kB minified bundle warning.
