CREATE TABLE inventory_revision (
    kind text NOT NULL CHECK(kind IN ('cinema','event')),
    resource_id bigint NOT NULL, version bigint NOT NULL DEFAULT 1,
    PRIMARY KEY(kind,resource_id)
);
INSERT INTO inventory_revision(kind,resource_id) SELECT 'cinema',id FROM movie_show;
INSERT INTO inventory_revision(kind,resource_id) SELECT 'event',id FROM event_session;
CREATE FUNCTION bump_cinema_revision() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO inventory_revision(kind,resource_id) VALUES('cinema',COALESCE(NEW.show_id,OLD.show_id))
    ON CONFLICT(kind,resource_id) DO UPDATE SET version=inventory_revision.version+1;
    RETURN NULL;
END $$;
CREATE TRIGGER cinema_inventory_changed AFTER INSERT OR UPDATE OR DELETE ON show_seat
FOR EACH ROW EXECUTE FUNCTION bump_cinema_revision();
CREATE FUNCTION bump_event_revision() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE resource bigint;
BEGIN
    IF TG_TABLE_NAME='event_session' THEN resource=COALESCE(NEW.id,OLD.id);
    ELSE resource=COALESCE(NEW.session_id,OLD.session_id); END IF;
    INSERT INTO inventory_revision(kind,resource_id) VALUES('event',resource)
    ON CONFLICT(kind,resource_id) DO UPDATE SET version=inventory_revision.version+1;
    RETURN NULL;
END $$;
CREATE TRIGGER event_tier_changed AFTER INSERT OR UPDATE OR DELETE ON admission_tier
FOR EACH ROW EXECUTE FUNCTION bump_event_revision();
CREATE TRIGGER event_session_changed AFTER INSERT OR UPDATE ON event_session
FOR EACH ROW EXECUTE FUNCTION bump_event_revision();
