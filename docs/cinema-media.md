# Real cinema directory and auditorium media

The Greater Noida directory contains eight public venue entries, reviewed on 9 December 2026. These are venue facts, not connected booking inventory. Names and neighbourhoods were checked against the linked source pages: [BookMyShow's directory](https://in.bookmyshow.com/greater-noida/cinemas), [MSX Mall](https://msxmall.co.in/), [Rajhans on District](https://www.district.in/movies/rajhans-cinemas-greater-noida-w-noida-CD17667), [US Cinemas on District](https://www.district.in/movies/us-cinemas-europa-lux-galaxy-blue-sapphire-CD40328) and the linked eBox listing. Source links and review dates are displayed on every card.

The directory is intentionally separate from seeded cinema inventory. It is not exhaustive, does not infer auditorium names or coordinates, and does not claim live showtimes. Search works by cinema name or neighbourhood. Exact nearby-distance sorting is unavailable until coordinates are verified. Real photos, tours and per-auditorium schedules are marked unavailable, as requested by the owner. No cinema photographs were copied from third-party sites. The eight venue facts do not establish a commercial relationship with those cinemas.

## Image management

Provisioned CINEMA_MANAGER accounts can visit `/cinema-manager`, choose an owned screen, and upload a JPEG or PNG. Ownership is enforced on the server. Role assignment and cinema ownership continue to be administrator-provisioned database operations; customers cannot self-promote. The account page links to the media manager for authorized users.

POST `/api/v1/cinema-management/screens/{screen}/media` accepts multipart `file`, `kind` (PHOTO or PANORAMA), `caption`, `credit`, `capturedOn`, and `rightsConfirmed=true`. Up to 12 images per screen are allowed. Each upload is limited to 8 MB and 16 megapixels, with dimensions between 64–8192 wide and 64–4096 high. A panorama must have a 2:1 equirectangular ratio. Image bytes are decoded and re-encoded as JPEG to discard embedded metadata. PostgreSQL stores the bytes for this small local deployment; a larger deployment should use an authorized object store with an explicit cost policy.

Public GET routes list media under `/api/v1/cinema/screens/{screen}/media` or `/api/v1/cinema/shows/{show}/media`. `/api/v1/cinema/media/{id}` serves the JPEG. DELETE at the corresponding manager screen/media route removes an owned image.

The booking page offers an expandable gallery. Real panorama images open in a separate 360° viewer, labelled with their caption, credit and capture date. A photograph has one capture position and is never presented as the exact view from every selected seat. Actual screen media and the generated 3D auditorium preview remain visibly distinct.

## Verify

```sh
mvn -f backend/pom.xml verify
python3 -B scripts/test_cinema_media.py
python3 -B scripts/test_cinema.py
(cd frontend && npm run build)
```

The integration suite covers directory/demo separation, ownership, role enforcement, image decoding, panorama dimensions, screen association, serving and removal. Browser verification rendered and rotated an explicitly labelled synthetic panorama fixture, then removed that fixture and temporary test-manager assignment. No real auditorium tour is bundled.

## Current real-data limits

No authorized cinema inventory feed or auditorium media source has been supplied. Free public venue facts and source links are available. TMDB's [official FAQ](https://developer.themoviedb.org/docs/faq) permits free non-commercial movie metadata with attribution and an API key; it does not provide this project's mall inventory. No TMDB integration is active. Do not label generic movie release data as live local showtimes. Real event and restaurant inventory also require a reliable source or owner-managed entries.

## Major-city extension (10 December 2026)

The directory now contains 46 records across 20 cities. Greater Noida has eight, and the other 19 cities each have two curated public venue entries. V10 records source URLs and review dates. This coverage is deliberately labelled incomplete. The homepage and Movies category display the selected city's directory; no city is treated as the sole target. Live auditorium schedules, real seat inventory and licensed media are still unavailable for these directory venues. Events and dining source coverage is a separate pending integration.

## Source-aware directory gallery extension

V11 adds separate mall, cinema/lobby and auditorium galleries. A sourced show references its exact auditorium; expired schedules are omitted. No real schedule feed is populated. Isolated tests verify two shows in Audi 1 and three in Audi 2 without leaking those fixtures into the preview.

Two bundled licensed Chennai photographs show Phoenix Marketcity's exterior and PVR VR Chennai's lobby/entrance. They are not numbered auditorium photographs. Credits and licenses are in `frontend/public/venue-photos/ATTRIBUTION.md`. Missing photographs and 360-degree tours stay explicitly unavailable. Manager-owned screen uploads remain separate from this public directory.
