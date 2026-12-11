ALTER TABLE movie_show ADD COLUMN cancelled boolean NOT NULL DEFAULT false;
CREATE FUNCTION bump_show_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 INSERT INTO inventory_revision(kind,resource_id) VALUES('cinema',NEW.id)
 ON CONFLICT(kind,resource_id) DO UPDATE SET version=inventory_revision.version+1;
 RETURN NEW;
END $$;
CREATE TRIGGER show_status_changed AFTER UPDATE OF cancelled ON movie_show FOR EACH ROW EXECUTE FUNCTION bump_show_revision();
