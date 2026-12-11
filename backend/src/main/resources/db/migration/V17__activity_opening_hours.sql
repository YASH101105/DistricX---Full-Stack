-- Keep automatically extended demo slots within manager-configured hours.
CREATE OR REPLACE FUNCTION extend_demo_activity_slots() RETURNS void LANGUAGE sql AS $$
 INSERT INTO activity_slot(resource_id,listing_id,starts_at,ends_at,price)
 SELECT r.id,l.id,t.starts_at,t.starts_at+CASE a.category WHEN 'DINING' THEN interval '90 minutes' ELSE interval '1 hour' END,
 CASE a.category WHEN 'DINING' THEN 0 ELSE l.price_inr END
 FROM bookable_resource r JOIN activity_venue a ON a.venue_id=r.venue_id
 JOIN listing l ON l.venue_id=a.venue_id JOIN experience e ON e.id=l.experience_id AND e.category_code=a.category
 JOIN venue v ON v.id=a.venue_id JOIN city c ON c.id=v.city_id
 CROSS JOIN generate_series(0,28) n
 CROSS JOIN LATERAL(SELECT (now() AT TIME ZONE c.time_zone)::date+n AS day) d
 CROSS JOIN LATERAL(SELECT (d.day+l.local_start) AT TIME ZONE c.time_zone starts_at) t
 WHERE l.mode='DEMO' AND r.active
 AND l.local_start>=a.opens_at
 AND (t.starts_at+CASE a.category WHEN 'DINING' THEN interval '90 minutes' ELSE interval '1 hour' END) AT TIME ZONE c.time_zone <= d.day+a.closes_at AND extract(isodow FROM d.day)=l.iso_weekday AND t.starts_at>now()
 ON CONFLICT DO NOTHING;
$$;
