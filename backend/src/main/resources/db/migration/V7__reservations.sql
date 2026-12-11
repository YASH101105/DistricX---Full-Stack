CREATE TABLE reservation (
    id uuid PRIMARY KEY, owner_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
    request_key uuid NOT NULL, request_body text NOT NULL,
    status text NOT NULL DEFAULT 'RESERVED' CHECK(status IN ('RESERVED','EXPIRED','CANCELLED')),
    expires_at timestamptz NOT NULL, created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    total numeric(14,2) NOT NULL DEFAULT 0, UNIQUE(owner_id,request_key)
);
CREATE INDEX reservation_expiry ON reservation(expires_at) WHERE status='RESERVED';
CREATE TABLE reservation_item (
    reservation_id uuid NOT NULL REFERENCES reservation ON DELETE CASCADE,
    show_id bigint, seat_id bigint, tier_id bigint REFERENCES admission_tier,
    quantity integer NOT NULL CHECK(quantity BETWEEN 1 AND 10), unit_price numeric(12,2) NOT NULL,
    CHECK((tier_id IS NULL AND show_id IS NOT NULL AND seat_id IS NOT NULL AND quantity=1)
       OR (tier_id IS NOT NULL AND show_id IS NULL AND seat_id IS NULL)),
    FOREIGN KEY(show_id,seat_id) REFERENCES show_seat(show_id,seat_id)
);
CREATE UNIQUE INDEX reservation_seat_once ON reservation_item(reservation_id,show_id,seat_id);
CREATE UNIQUE INDEX reservation_tier_once ON reservation_item(reservation_id,tier_id);
ALTER TABLE show_seat ADD COLUMN reservation_id uuid REFERENCES reservation ON DELETE SET NULL;
CREATE TABLE reservation_history (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reservation_id uuid NOT NULL REFERENCES reservation ON DELETE CASCADE,
    status text NOT NULL, recorded_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE FUNCTION release_reservation_inventory() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status='RESERVED' THEN
        UPDATE show_seat SET status='AVAILABLE',reservation_id=NULL
        WHERE reservation_id=OLD.id AND status='HELD';
        UPDATE admission_tier t SET allocated=t.allocated-i.quantity
        FROM reservation_item i WHERE i.reservation_id=OLD.id AND i.tier_id=t.id;
    END IF;
    IF TG_OP='UPDATE' THEN RETURN NEW; END IF;
    RETURN OLD;
END $$;
CREATE TRIGGER release_on_state BEFORE UPDATE OF status ON reservation
FOR EACH ROW WHEN (OLD.status='RESERVED' AND NEW.status<>'RESERVED')
EXECUTE FUNCTION release_reservation_inventory();
CREATE TRIGGER release_on_delete BEFORE DELETE ON reservation
FOR EACH ROW EXECUTE FUNCTION release_reservation_inventory();
CREATE FUNCTION record_reservation_state() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO reservation_history(reservation_id,status) VALUES(NEW.id,NEW.status);
    RETURN NEW;
END $$;
CREATE TRIGGER reservation_created AFTER INSERT ON reservation FOR EACH ROW EXECUTE FUNCTION record_reservation_state();
CREATE TRIGGER reservation_changed AFTER UPDATE OF status ON reservation
FOR EACH ROW WHEN (OLD.status<>NEW.status) EXECUTE FUNCTION record_reservation_state();
