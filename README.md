# DistrictX

DistrictX is a free, locally runnable full-stack **demo** for discovering and booking movies, events, restaurant tables and sports courts. React talks to a Java API backed by PostgreSQL. The charcoal/violet interface takes inspiration from the supplied District references and uses independent DistrictX branding.

There are 20 selectable cities, 46 sourced public cinema directory entries, and recurring **demo booking inventory in the original 10 cities**. Public directory entries do not imply live showtimes or bookable commercial inventory. Payments, gift cards and tickets are explicitly simulated.

![DistrictX discovery homepage](docs/dark-discovery.jpg)

## Run without Docker

Use JDK 25, Maven, Node 24, npm, Python 3.9+ and PostgreSQL 17. Follow the [native setup guide](docs/native-run.md) once to create a private configuration and local database. Run from the project root.

```sh
mvn -f backend/pom.xml verify
npm --prefix frontend ci
npm --prefix frontend run build
python3 scripts/run_native.py
```

Open [DistrictX](http://127.0.0.1:8088) using the port printed by the launcher. The default API health page is [here](http://127.0.0.1:8080/api/v1/health). Press Ctrl-C to stop the frontend and API together. PostgreSQL stays running.

## Repository guide

| Path | Contents |
|---|---|
| backend/ | Spring MVC API, JDBC readiness probe, JPA configuration, Flyway migrations and JUnit tests |
| frontend/ | React, TypeScript, Vite proxy, status UI and npm lockfile |
| scripts/ | Integration suites, private configuration, bootstrap, backup and source packaging |
| infrastructure/, docker-compose.yml and compose.full.yml | Database-only and complete local container stacks |
| docs/ | Architecture, database, API, test results, security, deployment and progress |
| .github/workflows/ | Public-repository build, integration and container checks |
| AGENTS.md | Project instructions for future contributors |

The Spring Boot 4.2.0 parent manages the runtime dependency set. The packaged application includes Hibernate 7.4.15.Final, Flyway 12.11.0 and PostgreSQL JDBC 42.7.14. JUnit Jupiter is pinned to the requested 5.x line. The frontend pins React 19.3.1, TypeScript 5.8.3 and Vite 7.3.7. [Spring Boot compatibility](https://docs.spring.io/spring-boot/system-requirements.html)

## Implemented workflows

- Private favourites, city-filtered recommendations and reasons for each suggestion at `/saved`.
- Event availability alerts, booking filters, payment history and refund history at `/bookings`.
- Scoped daily and venue reports, CSV exports and an administrator delivery dashboard at `/reports`.
- Verified accounts, password recovery, rotating sessions, role and ownership checks.
- City/category discovery, filtering and search; separate sourced cinema directory and attributed galleries.
- Cinema seats and interactive 3D preview, event ticket tiers, dining tables and sports slots.
- Expiring holds, database-enforced conflict protection, SSE refresh and optional local Redis hints.
- Server-priced demo checkout, coupon, simulated gift credit, booking history, cancellation and refunds.
- Downloadable QR/PDF demo tickets, assigned venue verification and one-time admission.
- In-app notifications and a durable local-file notification outbox.
- Cinema/event/restaurant/sports management at `/business`; authorized photos at `/cinema-manager`.
- Operations/support at `/operations`, venue profile/menu controls, audit and review moderation.

[Current status and limitations](docs/progress.md) · [Architecture](docs/architecture.md) · [Database](docs/database.md) · [API](docs/api.md) · [Testing](docs/testing.md) · [Security](docs/security.md) · [Deployment and backup](docs/deployment.md)

## Accounts and first administrator

Register at `/account`. With the local configuration, read the verification code from your private `.districtx-mail` folder. There are no shipped passwords or public administrator accounts. After verifying your account, the database owner can initialize the first super administrator:

```sh
PGHOST=127.0.0.1 PGUSER=districtx PGDATABASE=districtx \
  PGPASSWORD="$DB_PASSWORD" python3 scripts/bootstrap_admin.py your-email@example.com
```

This refuses to run if a super administrator already exists. Later role and venue assignments use `/operations`. Customers use `/bookings`; assigned staff use `/verify-ticket`.

## Verify and package

```sh
mvn -f backend/pom.xml verify
(cd frontend && npm ci && npm run build)
# Requires a local PostgreSQL role permitted to create disposable databases:
python3 scripts/test_all.py
(cd frontend && npx playwright install chromium)
python3 scripts/test_browser.py
# Packaging uses the checked-out Git repository.
python3 scripts/package_source.py
```

The ZIP is a source snapshot next to the repository. Re-run packaging after edits; an older downloaded ZIP never updates itself. Generated dependencies, secrets, mail, database backups and build output are excluded.

## Cost and boundaries

The core runs without third-party API keys or subscriptions. Native PostgreSQL is the reference setup; [local containers](docs/deployment.md) are optional. No paid host or real payment gateway is enabled.

This is a functioning full-stack DEMO, not a commercial ticket seller. Live cinema schedules, authorized partner booking, payouts, external email/SMS/push, comprehensive auditorium photos and verified real tours are not connected. Available photos retain source/license attribution. The procedural 3D auditorium is a preview, not a scanned real auditorium. See [verification results](docs/testing.md) for browser coverage and benchmark limitations. A public live URL has not been deployed.
