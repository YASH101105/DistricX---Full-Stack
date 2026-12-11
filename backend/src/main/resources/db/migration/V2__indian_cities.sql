INSERT INTO city (slug, name, time_zone)
SELECT slug, name, 'Asia/Kolkata' FROM (VALUES
    ('delhi','Delhi'), ('noida','Noida'), ('greater-noida','Greater Noida'),
    ('gurugram','Gurugram'), ('mumbai','Mumbai'), ('bengaluru','Bengaluru'),
    ('hyderabad','Hyderabad'), ('pune','Pune'), ('kolkata','Kolkata'),
    ('lucknow','Lucknow')
) AS cities(slug,name);
