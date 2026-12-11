CREATE TABLE demo_ticket (
 id uuid PRIMARY KEY,booking_id uuid NOT NULL UNIQUE REFERENCES booking,
 redeemed_at timestamptz,redeemed_by uuid REFERENCES account ON DELETE SET NULL
);
CREATE TABLE verifier_assignment (
 account_id uuid REFERENCES account ON DELETE CASCADE,venue_id bigint REFERENCES venue,
 PRIMARY KEY(account_id,venue_id)
);
CREATE TABLE ticket_scan_audit (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,actor_id uuid REFERENCES account ON DELETE SET NULL,
 ticket_id uuid REFERENCES demo_ticket, result text NOT NULL,scanned_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE notification_outbox (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,notification_id bigint NOT NULL UNIQUE REFERENCES booking_notification ON DELETE CASCADE,
 delivered_at timestamptz,attempts integer NOT NULL DEFAULT 0,last_error text
);
CREATE FUNCTION issue_demo_ticket() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 INSERT INTO demo_ticket(id,booking_id) VALUES(gen_random_uuid(),NEW.id);
 RETURN NEW;
END $$;
CREATE TRIGGER booking_ticket AFTER INSERT ON booking FOR EACH ROW EXECUTE FUNCTION issue_demo_ticket();
INSERT INTO demo_ticket(id,booking_id) SELECT gen_random_uuid(),id FROM booking;
CREATE FUNCTION queue_booking_notice() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 INSERT INTO notification_outbox(notification_id) VALUES(NEW.id);
 RETURN NEW;
END $$;
CREATE TRIGGER booking_notice_queued AFTER INSERT ON booking_notification FOR EACH ROW EXECUTE FUNCTION queue_booking_notice();
INSERT INTO notification_outbox(notification_id) SELECT id FROM booking_notification;
