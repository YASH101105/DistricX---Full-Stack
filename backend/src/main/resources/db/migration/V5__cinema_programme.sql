CREATE TABLE film (
    experience_id bigint PRIMARY KEY REFERENCES experience,
    duration_minutes smallint NOT NULL CHECK(duration_minutes BETWEEN 1 AND 600),
    certification text NOT NULL, released_on date NOT NULL
);
INSERT INTO film SELECT id,112,'U/A 13+',DATE '2026-10-16' FROM experience WHERE slug='last-picture';
INSERT INTO film SELECT id,78,'U',DATE '2026-09-04' FROM experience WHERE slug='wild-current';

CREATE TABLE film_credit (
    film_id bigint REFERENCES film, position smallint CHECK(position>0),
    person text NOT NULL, contribution text NOT NULL, PRIMARY KEY(film_id,position)
);
INSERT INTO film_credit
SELECT e.id,c.position,c.person,c.contribution FROM (VALUES
 ('last-picture',1,'Meera Sethi','Director'),('last-picture',2,'Riya Senapati','Projectionist'),
 ('last-picture',3,'Kabir Dev','Cinema owner'),('wild-current',1,'Sana Kamat','Director'),
 ('wild-current',2,'Neel Rajan','Narrator')
) c(slug,position,person,contribution) JOIN experience e ON e.slug=c.slug;

CREATE TABLE cinema_chain (id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,name text NOT NULL UNIQUE);
INSERT INTO cinema_chain(name) VALUES ('Lantern Picturehouses');
CREATE TABLE cinema (
    venue_id bigint PRIMARY KEY REFERENCES venue, chain_id bigint NOT NULL REFERENCES cinema_chain,
    manager_id uuid REFERENCES account ON DELETE SET NULL
);
INSERT INTO venue(city_id,name,street_address,latitude,longitude)
SELECT city_id,'Lantern Studio',street_address,latitude+0.005,longitude+0.005
FROM venue WHERE name='Lantern Cinema';
INSERT INTO cinema(venue_id,chain_id)
SELECT v.id,c.id FROM venue v CROSS JOIN cinema_chain c WHERE v.name IN ('Lantern Cinema','Lantern Studio');

CREATE TABLE screen (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, cinema_id bigint NOT NULL REFERENCES cinema,
    name text NOT NULL, projection text NOT NULL, UNIQUE(cinema_id,name)
);
INSERT INTO screen(cinema_id,name,projection) SELECT venue_id,'Screen 1','2D' FROM cinema;
CREATE TABLE auditorium_seat (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, screen_id bigint NOT NULL REFERENCES screen,
    row_label text NOT NULL, seat_number smallint NOT NULL CHECK(seat_number>0),
    tier text NOT NULL CHECK(tier IN ('STANDARD','PREMIUM','RECLINER')),
    accessible boolean NOT NULL, enabled boolean NOT NULL,
    UNIQUE(screen_id,row_label,seat_number), UNIQUE(id,screen_id)
);
INSERT INTO auditorium_seat(screen_id,row_label,seat_number,tier,accessible,enabled)
SELECT s.id,chr(64+r),n,CASE WHEN r<3 THEN 'STANDARD' WHEN r=3 THEN 'PREMIUM' ELSE 'RECLINER' END,
       r=1 AND n IN (1,8), NOT (r=3 AND n=8)
FROM screen s CROSS JOIN generate_series(1,4) r CROSS JOIN generate_series(1,8) n;

CREATE TABLE movie_show (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, screen_id bigint NOT NULL REFERENCES screen,
    film_id bigint NOT NULL REFERENCES film, starts_at timestamptz NOT NULL, ends_at timestamptz NOT NULL,
    standard_inr numeric(12,2) NOT NULL CHECK(standard_inr>=0), CHECK(ends_at>starts_at),
    UNIQUE(id,screen_id),
    EXCLUDE USING gist (int8range(screen_id,screen_id,'[]') WITH &&, tstzrange(starts_at,ends_at,'[)') WITH &&)
);
CREATE INDEX movie_show_film_time ON movie_show(film_id,starts_at);
CREATE TABLE show_seat (
    show_id bigint NOT NULL, screen_id bigint NOT NULL, seat_id bigint NOT NULL,
    price_inr numeric(12,2) NOT NULL CHECK(price_inr>=0),
    status text NOT NULL CHECK(status IN ('AVAILABLE','UNAVAILABLE','HELD','BOOKED')),
    PRIMARY KEY(show_id,seat_id),
    FOREIGN KEY(show_id,screen_id) REFERENCES movie_show(id,screen_id),
    FOREIGN KEY(seat_id,screen_id) REFERENCES auditorium_seat(id,screen_id)
);

CREATE FUNCTION initialise_show_inventory() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO show_seat(show_id,screen_id,seat_id,price_inr,status)
    SELECT NEW.id,NEW.screen_id,id,NEW.standard_inr+
        CASE tier WHEN 'PREMIUM' THEN 75 WHEN 'RECLINER' THEN 150 ELSE 0 END,
        CASE WHEN enabled THEN 'AVAILABLE' ELSE 'UNAVAILABLE' END
    FROM auditorium_seat WHERE screen_id=NEW.screen_id;
    RETURN NEW;
END $$;
CREATE TRIGGER populate_show_seats AFTER INSERT ON movie_show FOR EACH ROW EXECUTE FUNCTION initialise_show_inventory();

-- Materialise upcoming demo dates. The exclusion constraint makes reruns safe.
CREATE FUNCTION extend_demo_programme() RETURNS void LANGUAGE sql AS $$
    INSERT INTO movie_show(screen_id,film_id,starts_at,ends_at,standard_inr)
    SELECT s.id,f.experience_id,t.start_time,
           t.start_time+make_interval(mins=>f.duration_minutes),l.price_inr
    FROM listing l JOIN film f ON f.experience_id=l.experience_id
    JOIN venue origin ON origin.id=l.venue_id JOIN city c ON c.id=origin.city_id
    JOIN venue v ON v.city_id=c.id AND v.name IN ('Lantern Cinema','Lantern Studio')
    JOIN screen s ON s.cinema_id=v.id AND s.name='Screen 1'
    CROSS JOIN generate_series(0,28) delta
    CROSS JOIN LATERAL (SELECT (now() AT TIME ZONE c.time_zone)::date+delta AS local_day) d
    CROSS JOIN LATERAL (SELECT (d.local_day+l.local_start+
      CASE WHEN v.name='Lantern Studio' THEN interval '1 hour' ELSE interval '0' END)
      AT TIME ZONE c.time_zone AS start_time) t
    WHERE l.mode='DEMO' AND extract(isodow FROM d.local_day)=l.iso_weekday
    AND d.local_day>=f.released_on AND t.start_time>now()
    ORDER BY s.id,t.start_time ON CONFLICT DO NOTHING;
$$;
SELECT extend_demo_programme();
