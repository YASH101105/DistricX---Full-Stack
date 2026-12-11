CREATE TABLE activity_venue (
 venue_id bigint PRIMARY KEY REFERENCES venue,
 category text NOT NULL CHECK(category IN ('DINING','SPORTS')),
 manager_id uuid REFERENCES account ON DELETE SET NULL,
 cuisine_or_sport text NOT NULL, facilities text NOT NULL, policy text NOT NULL,
 opens_at time NOT NULL, closes_at time NOT NULL CHECK(closes_at>opens_at),
 price_for_two numeric(12,2) CHECK(price_for_two>=0)
);
CREATE TABLE menu_item (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 venue_id bigint NOT NULL REFERENCES activity_venue,
 name text NOT NULL, dietary text NOT NULL, price numeric(12,2) NOT NULL CHECK(price>=0)
);
CREATE TABLE bookable_resource (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 venue_id bigint NOT NULL REFERENCES activity_venue,
 name text NOT NULL, capacity integer NOT NULL CHECK(capacity BETWEEN 1 AND 10),
 active boolean NOT NULL DEFAULT true, UNIQUE(venue_id,name)
);
CREATE TABLE activity_slot (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 resource_id bigint NOT NULL REFERENCES bookable_resource,
 listing_id bigint NOT NULL REFERENCES listing,
 starts_at timestamptz NOT NULL, ends_at timestamptz NOT NULL,
 price numeric(12,2) NOT NULL CHECK(price>=0),
 cancelled boolean NOT NULL DEFAULT false,
 CHECK(ends_at>starts_at AND ends_at<=starts_at+interval '12 hours'),
 UNIQUE(resource_id,starts_at),
 EXCLUDE USING gist(int8range(resource_id,resource_id,'[]') WITH &&,tstzrange(starts_at,ends_at,'[)') WITH &&) WHERE(NOT cancelled)
);
INSERT INTO activity_venue(venue_id,category,cuisine_or_sport,facilities,policy,opens_at,closes_at,price_for_two)
SELECT id,CASE name WHEN 'Courtyard Kitchen' THEN 'DINING' ELSE 'SPORTS' END,
 CASE name WHEN 'Courtyard Kitchen' THEN 'Regional Indian · Vegetarian options' ELSE 'Tennis · Basketball' END,
 CASE name WHEN 'Courtyard Kitchen' THEN 'Indoor seating · Drinking water · Accessible entrance' ELSE 'Changing room · Drinking water · Equipment rental at venue' END,
 'DEMO only. Free cancellation before the slot starts. Arrive 10 minutes early. No real venue admission.',
 '08:00'::time,'23:00'::time,CASE name WHEN 'Courtyard Kitchen' THEN 1200 END
FROM venue WHERE name IN ('Courtyard Kitchen','Baseline Courts');
INSERT INTO menu_item(venue_id,name,dietary,price)
SELECT venue_id,t.name,t.dietary,t.price FROM activity_venue CROSS JOIN (VALUES
 ('Seasonal vegetable thali','Vegetarian',399),('Dal and rice bowl','Vegan',249),('Paneer tikka','Vegetarian · contains dairy',299)
) t(name,dietary,price) WHERE category='DINING';
INSERT INTO bookable_resource(venue_id,name,capacity)
SELECT venue_id,CASE category WHEN 'DINING' THEN 'Table ' ELSE 'Court ' END||n,
 CASE category WHEN 'DINING' THEN CASE n WHEN 1 THEN 2 ELSE 6 END ELSE 10 END
FROM activity_venue CROSS JOIN generate_series(1,2) n;
CREATE FUNCTION extend_demo_activity_slots() RETURNS void LANGUAGE sql AS $$
 INSERT INTO activity_slot(resource_id,listing_id,starts_at,ends_at,price)
 SELECT r.id,l.id,t.starts_at,t.starts_at+CASE a.category WHEN 'DINING' THEN interval '90 minutes' ELSE interval '1 hour' END,
 CASE a.category WHEN 'DINING' THEN 0 ELSE l.price_inr END
 FROM bookable_resource r JOIN activity_venue a ON a.venue_id=r.venue_id
 JOIN listing l ON l.venue_id=a.venue_id JOIN experience e ON e.id=l.experience_id AND e.category_code=a.category
 JOIN venue v ON v.id=a.venue_id JOIN city c ON c.id=v.city_id
 CROSS JOIN generate_series(0,28) n
 CROSS JOIN LATERAL(SELECT (now() AT TIME ZONE c.time_zone)::date+n AS day) d
 CROSS JOIN LATERAL(SELECT (d.day+l.local_start) AT TIME ZONE c.time_zone starts_at) t
 WHERE l.mode='DEMO' AND r.active AND extract(isodow FROM d.day)=l.iso_weekday AND t.starts_at>now()
 ON CONFLICT DO NOTHING;
$$;
SELECT extend_demo_activity_slots();
ALTER TABLE reservation_item ADD COLUMN slot_id bigint REFERENCES activity_slot;
ALTER TABLE reservation_item DROP CONSTRAINT reservation_item_check;
ALTER TABLE reservation_item ADD CHECK(
 (slot_id IS NOT NULL AND tier_id IS NULL AND show_id IS NULL AND seat_id IS NULL) OR
 (slot_id IS NULL AND tier_id IS NULL AND show_id IS NOT NULL AND seat_id IS NOT NULL AND quantity=1) OR
 (slot_id IS NULL AND tier_id IS NOT NULL AND show_id IS NULL AND seat_id IS NULL));
CREATE UNIQUE INDEX reservation_slot_once ON reservation_item(reservation_id,slot_id);
CREATE INDEX reservation_item_slot ON reservation_item(slot_id) WHERE slot_id IS NOT NULL;
