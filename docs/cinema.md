# Cinema programme · Milestone 4

Open Movies, choose a film and select a date. Each showtime opens the auditorium for that particular show. Pick seats to see their labels and combined price. Changing the show clears the preview. All films, credits, cinemas and screenings are fictional demo data. The local workflow requires no third-party API or payment service.

## Data and scheduling

V5 adds films and credits, cinema chains, cinemas, screens, physical seats, shows and per-show seat inventory. Two demo cinemas in each of the ten cities have a 32-seat auditorium with standard, premium, recliner and accessible positions. One seat is disabled for maintenance. A stored function extends demo screenings through the next 28 days on migration, at startup and every six hours.

The show insert copies its screen layout and prices into inventory in the same database transaction. A later change to a physical seat cannot change a previously created show's price. PostgreSQL rejects overlapping time ranges for the same screen, including concurrent insertions. Adjacent intervals can meet exactly at the end time. The film runtime determines the end time. An operator who needs a cleaning interval should leave a gap in the schedule.

## HTTP endpoints

| Endpoint under /api/v1 | Access and behaviour |
|---|---|
| GET /cinema/listings/{id} | Public. Accepts a movie discovery listing ID and returns film metadata, credits, city time zone and upcoming screenings across the city's cinemas. |
| GET /cinema/shows/{id}/seats | Public. Returns the physical label, accessibility, tier, snapshotted price and status for each seat at that upcoming screening. |
| GET /cinema-management/screens | CINEMA_MANAGER. Lists screens belonging to cinemas assigned to the signed-in manager. |
| POST /cinema-management/shows | CINEMA_MANAGER. Accepts screenId, filmId, startsAt (an ISO instant) and standardPrice. Returns 201 with the new show ID, 404 for an unassigned screen, or 409 for overlap. |

Manager requests follow the M2 bearer-token and custom-header contract. Cinema assignment uses cinema.manager_id. An authorized database operator provisions this mapping until the business dashboard milestone. New manager screenings require a release date on or before the local screening date and a start within the next 28 days. Demo premium and recliner prices add ₹75 and ₹150 to the standard price.

## Verification

With the README development environment and JDK 25 configured, run from the project root:

```sh
mvn -f backend/pom.xml verify
python3 -B scripts/test_cinema.py
python3 -B scripts/test_identity.py
(cd frontend && npm ci && npm run build)
```

The test database role needs permission to create a temporary database. With the API and frontend running, also run:

```sh
python3 scripts/test_discovery.py
./scripts/smoke.sh
```

Seat selection now supports expiring holds and an interactive 360° demo preview. See reservations.md and cinema-media.md. Payment, final ticketing and refunds remain later milestones.

![DistrictX movie seat preview](cinema-seats.jpg)
