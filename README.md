# DistrictX

DistrictX is a free, locally runnable full-stack **demo** for discovering and booking movies, events, restaurant tables and sports courts. React talks to a Java API backed by PostgreSQL. The charcoal/violet interface takes inspiration from the supplied District references and uses independent DistrictX branding.

There are 20 selectable cities, 46 sourced public cinema directory entries, and recurring **demo booking inventory in the original 10 cities**. Public directory entries do not imply live showtimes or bookable commercial inventory. Payments, gift cards and tickets are explicitly simulated.

![DistrictX discovery homepage](docs/dark-discovery.jpg)

## Run locally

Install JDK 25, Maven, Node 24, npm and PostgreSQL 17 or Docker Compose. Run the commands below from this repository. On a Homebrew Mac with several JDKs, select Java 25 first.

```sh
export JAVA_HOME="$(brew --prefix openjdk@25)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
mvn --version
```

Create the local configuration once. The initializer uses Python 3 to generate a database password and a 256-bit signing key in a private, Git-ignored file. It also upgrades an existing M1 configuration.

```sh
./scripts/init-env.sh
set -a
. ./.env
set +a
```

Choose one database setup. With Docker running and port 5432 free, run:

```sh
docker compose up -d --wait postgres
```

For native PostgreSQL, start your local PostgreSQL 17 server and run the following once as a local PostgreSQL administrator. The psql variable is quoted as a SQL literal and reads the generated password from the environment.

```sh
psql -X -v ON_ERROR_STOP=1 -d postgres <<'SQL'
\getenv dx_password DB_PASSWORD
CREATE ROLE districtx LOGIN PASSWORD :'dx_password';
CREATE DATABASE districtx OWNER districtx;
SQL
```

In the shell that loaded the environment, build and start the API:

```sh
mvn -f backend/pom.xml verify
java -Xmx256m -jar backend/target/districtx-api-0.1.0.jar
```

In a second terminal, build and start the browser app:

```sh
cd frontend
npm ci
npm run build
npm run dev
```

Open [DistrictX locally](http://localhost:5173). In a third terminal at the repository root, check the running application and inspect the migrated data:

```sh
./scripts/smoke.sh
psql -h 127.0.0.1 -U districtx -d districtx -W \
  -c 'select version, description, success from flyway_schema_history order by installed_rank' \
  -c 'select name, time_zone from city order by name'
```

Use Ctrl-C in each application terminal to stop it. For the Compose path, `docker compose stop postgres` preserves the data volume.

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
python3 scripts/package_source.py
```

The ZIP is a source snapshot next to the repository. Re-run packaging after edits; an older downloaded ZIP never updates itself. Generated dependencies, secrets, mail, database backups and build output are excluded.

## Cost and boundaries

The core runs without third-party API keys or subscriptions. Native PostgreSQL is the reference setup; [local containers](docs/deployment.md) are optional. No paid host or real payment gateway is enabled.

This is a functioning full-stack DEMO, not a commercial ticket seller. Live cinema schedules, authorized partner booking, payouts, external email/SMS/push, comprehensive auditorium photos and verified real tours are not connected. Available photos retain source/license attribution. The procedural 3D auditorium is a preview, not a scanned real auditorium. Broader production features, load certification and final visual review remain listed in the progress report. A public live URL has not been deployed.
