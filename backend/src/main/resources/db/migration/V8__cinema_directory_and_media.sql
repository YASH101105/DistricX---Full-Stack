-- Public venue facts are separate from the locally seeded booking inventory.
CREATE TABLE cinema_directory (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    city_id bigint NOT NULL REFERENCES city,
    name text NOT NULL, area text NOT NULL, source_url text NOT NULL,
    checked_on date NOT NULL,
    latitude numeric(9,6) CHECK(latitude BETWEEN -90 AND 90),
    longitude numeric(9,6) CHECK(longitude BETWEEN -180 AND 180),
    CHECK((latitude IS NULL)=(longitude IS NULL)),
    UNIQUE(city_id,name)
);
INSERT INTO cinema_directory(city_id,name,area,source_url,checked_on)
SELECT c.id,t.name,t.area,t.source_url,DATE '2026-12-09' FROM city c CROSS JOIN (VALUES
 ('PVR Gaur City','Gaur City Mall · Greater Noida West','https://in.bookmyshow.com/greater-noida/cinemas'),
 ('US Cinemas Galaxy Blue Sapphire','Galaxy Blue Sapphire Plaza · Greater Noida West','https://www.district.in/movies/us-cinemas-europa-lux-galaxy-blue-sapphire-CD40328'),
 ('Rajhans Cinemas','Galaxy Diamond Plaza · Greater Noida West','https://www.district.in/movies/rajhans-cinemas-greater-noida-w-noida-CD17667'),
 ('MSX Cinemas','MSX Mall · Swarn Nagri','https://msxmall.co.in/'),
 ('eBox Cinema Ansal Plaza','Ansal Plaza Mall · Pari Chowk','https://in.bookmyshow.com/cinemas/national-capital-region-ncr/ebox-cinema-ansal-plaza-mall-greater-noida/buytickets/eebc/20261209'),
 ('INOX Omaxe Connaught Place','Omaxe Connaught Place Mall · Beta II','https://in.bookmyshow.com/greater-noida/cinemas'),
 ('Cinépolis Grand Venice','Grand Venice Mall · near Pari Chowk','https://in.bookmyshow.com/greater-noida/cinemas'),
 ('eBox Cinema Sonic World','Sonic World Mall · Surajpur','https://in.bookmyshow.com/greater-noida/cinemas')
) t(name,area,source_url) WHERE c.slug='greater-noida';
CREATE TABLE auditorium_media (
    id uuid PRIMARY KEY, screen_id bigint NOT NULL REFERENCES screen ON DELETE CASCADE,
    kind text NOT NULL CHECK(kind IN ('PHOTO','PANORAMA')),
    caption text NOT NULL, credit text NOT NULL,
    captured_on date NOT NULL, uploaded_at timestamptz NOT NULL DEFAULT now(),
    uploaded_by uuid REFERENCES account ON DELETE SET NULL,
    content bytea NOT NULL CHECK(octet_length(content)<=8388608),
    width integer NOT NULL, height integer NOT NULL,
    CHECK(width BETWEEN 64 AND 8192 AND height BETWEEN 64 AND 4096),
    CHECK(kind<>'PANORAMA' OR width=height*2)
);
CREATE INDEX auditorium_media_screen ON auditorium_media(screen_id,uploaded_at);
