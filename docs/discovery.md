# Discovery · Milestone 3

The homepage is a city-based catalogue with category navigation, a photographic feature carousel, keyboard-accessible dialogs, autocomplete and local recent searches. The layout uses four cards per row on large screens and two on phones. The city choice stays on the device. Nearby search requests browser location only after the visitor presses the location button. /account and /status remain available.

V4 creates category, experience and listing relations, links them to venue and city, and adds a stored full-text vector with a PostgreSQL GIN index. Each of ten cities hosts eight fictional weekly programmes at four fictional venues. The city neighbourhoods provide geographic context. Prices are INR demo prices. The application computes the next occurrence in the city time zone, keeping the seed useful between development sessions. These occurrences have no sellable inventory.

## Read-only endpoints

- GET /api/v1/discovery/options returns city slugs and category codes with labels.
- GET /api/v1/discovery/listings returns items and hasMore. Parameters include city, category, q, language, maxPrice, date, sort, page and size. Page numbering starts at zero. The maximum page size is 48.
- Sort supports featured, price, soonest and distance. Supply both lat and lon for distance and optionally radiusKm. Distances measure approximate straight-line kilometres to demo venue coordinates. Device coordinates are sent to the local API.
- Search matches indexed words in the experience, organizer and category plus partial names of experiences, hosts, venues, neighbourhoods and cities within the selected city. The search box uses the same endpoint for suggestions.
- Editorial rank supplies the initial order. Reviews, attendance and purchase history will supply additional ranking signals when those features exist.

## Photography

Illustrative stock photos ship with the frontend, making runtime image delivery independent of third-party APIs. Original listing names and descriptions belong to the demo. [Pexels license](https://www.pexels.com/license/)

| Asset | Photo |
|---|---|
| stage.jpg | [1763075](https://www.pexels.com/photo/1763075/) |
| after-hours.jpg | [1190297](https://www.pexels.com/photo/1190297/) |
| cinema.jpg | [7991579](https://www.pexels.com/photo/7991579/) |
| screen.jpg | [799137](https://www.pexels.com/photo/799137/) |
| dining.jpg | [260922](https://www.pexels.com/photo/260922/) |
| food.jpg | [1640777](https://www.pexels.com/photo/1640777/) |
| court.jpg | [209977](https://www.pexels.com/photo/209977/) |
| sports.jpg | [1752757](https://www.pexels.com/photo/1752757/) |

## Verify

Start the API and frontend using the root README. Run the following from the repository root:

```sh
python3 scripts/test_discovery.py
./scripts/smoke.sh
```

Set API_URL and WEB_URL for nondefault ports. The discovery script checks the original M3 seed on a development database. The screenshot files discovery.jpg and discovery-mobile.jpg show the production frontend at 1280 and 390 pixels wide.
