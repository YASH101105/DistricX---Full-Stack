# Saved plans and recommendations

A signed-in customer can save an experience in its detail dialog and open it again from /saved. The Saved tab lists the account's choices, including listings with no upcoming availability. For you shows up to 12 available demo listings. A city filter with no matching inventory returns an empty list.

The API ranks matches for the preferred category, favourite cities, categories of other saved experiences and previously booked venues. It uses editorial rank, next available start and listing ID to break ties. Each card shows the reasons that apply. Nothing is sent to an external service. Schedules and prices can change before a hold.

Use GET /api/v1/me/recommendations with an optional city slug. GET /api/v1/me/favourites lists saved items. GET, POST and DELETE on /api/v1/me/favourites/{listingId} read, save and remove one listing. Requests use the existing signed-in account and mutation header. Saving the same listing twice succeeds once without duplicates. Each account can hold 200 saves. Removing a listing remains possible after a mode change.

Run `python3 scripts/test_personalization.py` against the packaged API and local test database server.
