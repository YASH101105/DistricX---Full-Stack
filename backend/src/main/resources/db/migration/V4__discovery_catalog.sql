CREATE TABLE category (
    code text PRIMARY KEY, label text NOT NULL UNIQUE, display_order smallint NOT NULL UNIQUE
);
INSERT INTO category VALUES ('EVENTS','Events',1),('MOVIES','Movies',2),('DINING','Dining',3),('SPORTS','Play',4);

CREATE TABLE experience (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug text NOT NULL UNIQUE, category_code text NOT NULL REFERENCES category,
    title text NOT NULL, genre text NOT NULL, description text NOT NULL,
    host_name text NOT NULL, language text NOT NULL, photo text NOT NULL,
    keywords text NOT NULL, editorial_rank smallint NOT NULL,
    search_terms tsvector GENERATED ALWAYS AS (
        to_tsvector('simple',title || ' ' || genre || ' ' || description || ' ' ||
        host_name || ' ' || keywords || ' ' || category_code || ' ' || language)
    ) STORED
);
CREATE INDEX experience_text_idx ON experience USING gin(search_terms);
CREATE TABLE listing (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    experience_id bigint NOT NULL REFERENCES experience, venue_id bigint NOT NULL REFERENCES venue,
    iso_weekday smallint NOT NULL CHECK (iso_weekday BETWEEN 1 AND 7),
    local_start time NOT NULL, price_inr numeric(12,2) NOT NULL CHECK(price_inr>=0),
    mode text NOT NULL DEFAULT 'DEMO' CHECK(mode IN ('DEMO','NATIVE','PARTNER')),
    UNIQUE(experience_id,venue_id)
);
CREATE INDEX listing_venue_idx ON listing(venue_id);

INSERT INTO experience(slug,category_code,title,genre,description,host_name,language,photo,keywords,editorial_rank) VALUES
('after-hours','EVENTS','After Hours','Electronic music','A late-evening open-air session of house, breaks and live electronic sets.','Signal Sound Collective','Instrumental','stage','concert festival dj live music',1),
('last-picture','MOVIES','The Last Picture','Independent cinema','A projectionist returns to the neighbourhood cinema where she grew up for one final screening.','Frame Assembly','Hindi','cinema','film drama movie cinema',2),
('supper-club','DINING','The Courtyard Table','Supper club','A shared table and a seasonal tasting menu of regional small plates.','Common Table Kitchen','English','dining','restaurant dinner food indian vegetarian',3),
('clay-court','SPORTS','Clay Court Social','Tennis','A friendly evening of doubles, with rotating partners and a warm-up for new players.','Baseline Club','English','court','play sports racket tennis doubles',4),
('electric-avenue','EVENTS','Electric Avenue','Live bands','An intimate gig pairing indie guitar bands with an acoustic opening set.','Signal Sound Collective','English','after-hours','concert rock indie music',5),
('wild-current','MOVIES','Wild Current','Nature documentary','A river journey following the wildlife that depends on seasonal floodplains.','Frame Assembly','English','screen','film nature movie wildlife',6),
('market-lunch','DINING','Market Lunch','Seasonal dining','A colourful plant-forward lunch inspired by the produce at the morning market.','Common Table Kitchen','Hindi','food','restaurant vegetarian lunch food',7),
('half-court','SPORTS','Half Court Sundays','Basketball','A morning of pick-up basketball and short three-on-three games.','Baseline Club','English','sports','play sports court hoops',8);

WITH places(slug,area,lat,lon) AS (VALUES
 ('delhi','Hauz Khas',28.549,77.204),('noida','Sector 18',28.570,77.324),
 ('greater-noida','Knowledge Park',28.468,77.490),('gurugram','Sector 29',28.469,77.063),
 ('mumbai','Bandra',19.060,72.836),('bengaluru','Indiranagar',12.978,77.640),
 ('hyderabad','Jubilee Hills',17.432,78.408),('pune','Koregaon Park',18.537,73.893),
 ('kolkata','Ballygunge',22.528,88.365),('lucknow','Gomti Nagar',26.856,81.010)
), spaces(name,delta) AS (VALUES ('Signal Yard',0.000),('Lantern Cinema',0.003),('Courtyard Kitchen',0.006),('Baseline Courts',0.009))
INSERT INTO venue(city_id,name,street_address,latitude,longitude)
SELECT c.id,s.name,p.area,p.lat+s.delta,p.lon+s.delta FROM places p JOIN city c ON c.slug=p.slug CROSS JOIN spaces s;

WITH programme(slug,space,weekday,start_time,price) AS (VALUES
 ('after-hours','Signal Yard',6,'19:00'::time,699),('last-picture','Lantern Cinema',5,'18:30',249),
 ('supper-club','Courtyard Kitchen',6,'20:00',899),('clay-court','Baseline Courts',7,'16:00',350),
 ('electric-avenue','Signal Yard',5,'20:00',499),('wild-current','Lantern Cinema',7,'11:00',199),
 ('market-lunch','Courtyard Kitchen',7,'12:30',599),('half-court','Baseline Courts',7,'09:00',0)
)
INSERT INTO listing(experience_id,venue_id,iso_weekday,local_start,price_inr)
SELECT e.id,v.id,p.weekday,p.start_time,p.price FROM programme p JOIN experience e ON e.slug=p.slug
JOIN venue v ON v.name=p.space;
