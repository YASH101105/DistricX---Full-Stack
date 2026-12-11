CREATE TABLE organizer (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_id uuid UNIQUE REFERENCES account ON DELETE SET NULL,
    name text NOT NULL
);
CREATE TABLE event_programme (
    listing_id bigint PRIMARY KEY REFERENCES listing,
    organizer_id bigint NOT NULL REFERENCES organizer,
    rules text NOT NULL, minimum_age smallint NOT NULL CHECK(minimum_age BETWEEN 0 AND 100),
    repeat_demo boolean NOT NULL DEFAULT false
);
CREATE TABLE event_session (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    listing_id bigint NOT NULL REFERENCES event_programme,
    starts_at timestamptz NOT NULL, ends_at timestamptz NOT NULL,
    opens_at timestamptz NOT NULL, closes_at timestamptz NOT NULL,
    cancelled boolean NOT NULL DEFAULT false,
    UNIQUE(listing_id,starts_at),
    CHECK(opens_at<closes_at AND closes_at<=starts_at AND starts_at<ends_at)
);
CREATE TABLE admission_tier (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id bigint NOT NULL REFERENCES event_session, label text NOT NULL,
    price numeric(12,2) NOT NULL CHECK(price>=0),
    early_price numeric(12,2), early_until timestamptz,
    capacity integer NOT NULL CHECK(capacity BETWEEN 0 AND 100000),
    allocated integer NOT NULL DEFAULT 0 CHECK(allocated BETWEEN 0 AND capacity),
    UNIQUE(session_id,label),
    CHECK((early_price IS NULL)=(early_until IS NULL)),
    CHECK(early_price>=0 AND early_price<=price)
);
INSERT INTO organizer(name) VALUES ('Signal Sound Collective');
INSERT INTO event_programme
SELECT l.id,o.id,'Bring photo ID. Entry closes at the advertised start time.',18,true
FROM listing l JOIN experience e ON e.id=l.experience_id JOIN organizer o ON o.name=e.host_name
WHERE e.category_code='EVENTS';

CREATE FUNCTION extend_demo_events() RETURNS void LANGUAGE sql AS $$
    WITH added AS (
        INSERT INTO event_session(listing_id,starts_at,ends_at,opens_at,closes_at)
        SELECT l.id,t.start_time,t.start_time+interval '2 hours',t.start_time-interval '35 days',t.start_time
        FROM event_programme p JOIN listing l ON l.id=p.listing_id
        JOIN venue v ON v.id=l.venue_id JOIN city c ON c.id=v.city_id
        CROSS JOIN generate_series(0,28) n
        CROSS JOIN LATERAL (SELECT (now() AT TIME ZONE c.time_zone)::date+n AS day) d
        CROSS JOIN LATERAL (SELECT (d.day+l.local_start) AT TIME ZONE c.time_zone AS start_time) t
        WHERE p.repeat_demo AND extract(isodow FROM d.day)=l.iso_weekday AND t.start_time>now()
        ORDER BY l.id,t.start_time ON CONFLICT DO NOTHING RETURNING id,listing_id,starts_at
    )
    INSERT INTO admission_tier(session_id,label,price,early_price,early_until,capacity)
    SELECT a.id,t.label,l.price_inr+t.extra,
           CASE WHEN t.extra=0 THEN l.price_inr-100 END,
           CASE WHEN t.extra=0 THEN a.starts_at-interval '7 days' END,t.capacity
    FROM added a JOIN listing l ON l.id=a.listing_id
    CROSS JOIN (VALUES ('General admission',0,120),('VIP balcony',500,30)) t(label,extra,capacity);
$$;
SELECT extend_demo_events();

CREATE VIEW event_ticket_inventory AS
SELECT t.id,t.session_id,t.label,t.price,t.early_price,t.early_until,t.capacity,t.allocated,
       t.capacity-t.allocated AS remaining,
       CASE WHEN now()<t.early_until THEN t.early_price ELSE t.price END AS effective_price,
       CASE WHEN s.cancelled THEN 'CANCELLED' WHEN now()>=s.closes_at THEN 'CLOSED'
            WHEN now()<s.opens_at THEN 'UPCOMING' WHEN t.capacity=t.allocated THEN 'SOLD_OUT'
            ELSE 'ON_SALE' END AS sale_status
FROM admission_tier t JOIN event_session s ON s.id=t.session_id;
