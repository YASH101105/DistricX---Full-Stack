CREATE TABLE event_waitlist (
 id uuid PRIMARY KEY,
 owner_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
 tier_id bigint NOT NULL REFERENCES admission_tier,
 quantity integer NOT NULL CHECK(quantity BETWEEN 1 AND 10),
 status text NOT NULL DEFAULT 'WAITING' CHECK(status IN ('WAITING','NOTIFIED','CLOSED','LEFT')),
 created_at timestamptz NOT NULL DEFAULT now(),
 notified_at timestamptz,
 updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX event_waitlist_active ON event_waitlist(owner_id,tier_id) WHERE status='WAITING';
CREATE INDEX event_waitlist_owner ON event_waitlist(owner_id,created_at);
CREATE INDEX event_waitlist_pending ON event_waitlist(status) WHERE status IN ('WAITING','NOTIFIED');

-- Availability alerts have no booking yet but use the existing private outbox.
ALTER TABLE booking_notification ALTER COLUMN booking_id DROP NOT NULL;
ALTER TABLE booking_notification ADD COLUMN waitlist_id uuid REFERENCES event_waitlist ON DELETE CASCADE;
ALTER TABLE booking_notification ADD CHECK ((booking_id IS NOT NULL)::integer + (waitlist_id IS NOT NULL)::integer = 1);
CREATE UNIQUE INDEX waitlist_notice_once ON booking_notification(waitlist_id,message) WHERE waitlist_id IS NOT NULL;
