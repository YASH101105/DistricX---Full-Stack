-- Public cinema identity is separate from seeded demo booking inventory.
CREATE TABLE directory_auditorium (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 cinema_id bigint NOT NULL REFERENCES cinema_directory ON DELETE CASCADE,
 name text NOT NULL, source_url text NOT NULL CHECK(source_url LIKE 'https://%'),
 checked_on date NOT NULL, UNIQUE(cinema_id,name), UNIQUE(id,cinema_id)
);
CREATE TABLE directory_photo (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 cinema_id bigint NOT NULL REFERENCES cinema_directory ON DELETE CASCADE,
 auditorium_id bigint,
 category text NOT NULL CHECK(category IN ('MALL','CINEMA','AUDITORIUM')),
 kind text NOT NULL DEFAULT 'PHOTO' CHECK(kind IN ('PHOTO','PANORAMA')),
 path text NOT NULL CHECK(path ~ '^/venue-photos/[a-z0-9-]+\.(jpg|png|webp)$'),
 caption text NOT NULL, author text NOT NULL, captured_on date,
 source_url text NOT NULL CHECK(source_url LIKE 'https://%'),
 license text NOT NULL, license_url text NOT NULL CHECK(license_url LIKE 'https://%'),
 CHECK((category='AUDITORIUM')=(auditorium_id IS NOT NULL)),
 CHECK(kind<>'PANORAMA' OR category='AUDITORIUM'),
 FOREIGN KEY(auditorium_id,cinema_id) REFERENCES directory_auditorium(id,cinema_id) ON DELETE CASCADE
);
CREATE TABLE directory_showtime (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 cinema_id bigint NOT NULL REFERENCES cinema_directory ON DELETE CASCADE,
 auditorium_id bigint, movie_title text NOT NULL,
 starts_at timestamptz NOT NULL, source_url text NOT NULL CHECK(source_url LIKE 'https://%'),
 checked_at timestamptz NOT NULL, valid_until timestamptz NOT NULL,
 CHECK(valid_until>checked_at AND valid_until<=checked_at+interval '24 hours'),
 FOREIGN KEY(auditorium_id,cinema_id) REFERENCES directory_auditorium(id,cinema_id) ON DELETE CASCADE,
 UNIQUE(cinema_id,movie_title,starts_at,auditorium_id)
);
CREATE INDEX directory_photo_cinema ON directory_photo(cinema_id,auditorium_id);
CREATE INDEX directory_showtime_cinema ON directory_showtime(cinema_id,starts_at);
INSERT INTO directory_photo(cinema_id,category,path,caption,author,captured_on,source_url,license,license_url)
SELECT d.id,t.category,t.path,t.caption,t.author,t.captured_on::date,t.source_url,t.license,t.license_url
FROM cinema_directory d JOIN city c ON c.id=d.city_id CROSS JOIN (VALUES
('INOX LUXE Phoenix Market City','MALL','/venue-photos/phoenix-chennai.jpg','Phoenix MarketCity mall exterior','Ashwin Kumar','2015-10-02','https://commons.wikimedia.org/wiki/File:Phoenix_Market_City_(21812542780).jpg','CC BY-SA 2.0','https://creativecommons.org/licenses/by-sa/2.0/'),
('PVR VR Chennai','CINEMA','/venue-photos/pvr-vr-chennai.jpg','PVR entrance and lobby at VR Chennai','Hexatron93','2023-02-19','https://commons.wikimedia.org/wiki/File:PVR_VR_Mall_1.jpg','CC BY-SA 4.0','https://creativecommons.org/licenses/by-sa/4.0/')
) t(name,category,path,caption,author,captured_on,source_url,license,license_url)
WHERE c.slug='chennai' AND d.name=t.name;
