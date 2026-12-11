ALTER TABLE reservation DROP CONSTRAINT reservation_status_check;
ALTER TABLE reservation ADD CHECK(status IN ('RESERVED','CONFIRMED','EXPIRED','CANCELLED'));
DROP TRIGGER release_on_state ON reservation;
CREATE OR REPLACE FUNCTION release_reservation_inventory() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF OLD.status IN ('RESERVED','CONFIRMED') AND (TG_OP='DELETE' OR NEW.status IN ('EXPIRED','CANCELLED')) THEN
  UPDATE show_seat SET status='AVAILABLE',reservation_id=NULL WHERE reservation_id=OLD.id AND status IN ('HELD','BOOKED');
  UPDATE admission_tier t SET allocated=t.allocated-i.quantity FROM reservation_item i WHERE i.reservation_id=OLD.id AND i.tier_id=t.id;
 END IF;
 IF TG_OP='UPDATE' THEN RETURN NEW; END IF;
 RETURN OLD;
END $$;
CREATE TRIGGER release_on_state BEFORE UPDATE OF status ON reservation
FOR EACH ROW WHEN(OLD.status<>NEW.status) EXECUTE FUNCTION release_reservation_inventory();
CREATE TABLE demo_coupon (
 code text PRIMARY KEY, percent integer NOT NULL CHECK(percent BETWEEN 1 AND 100),
 max_discount numeric(12,2) NOT NULL CHECK(max_discount>=0),
 min_spend numeric(12,2) NOT NULL CHECK(min_spend>=0),
 max_uses integer NOT NULL CHECK(max_uses>0),
 expires_at timestamptz NOT NULL, active boolean NOT NULL DEFAULT true
);
INSERT INTO demo_coupon VALUES ('WELCOME10',10,200,100,10000,now()+interval '1 year',true);
CREATE TABLE demo_gift_card (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL UNIQUE REFERENCES account ON DELETE CASCADE,
 balance numeric(12,2) NOT NULL DEFAULT 1000 CHECK(balance>=0 AND balance<=1000),
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE booking (
 id uuid PRIMARY KEY, owner_id uuid REFERENCES account ON DELETE SET NULL,
 reservation_id uuid UNIQUE REFERENCES reservation ON DELETE SET NULL,
 venue_id bigint NOT NULL REFERENCES venue,
 status text NOT NULL CHECK(status IN ('CONFIRMED','CANCELLED')),
 mode text NOT NULL DEFAULT 'DEMO' CHECK(mode='DEMO'),
 title text NOT NULL, venue_name text NOT NULL, city text NOT NULL,
 starts_at timestamptz NOT NULL, ends_at timestamptz NOT NULL,
 summary text NOT NULL, subtotal numeric(14,2) NOT NULL CHECK(subtotal>=0),
 discount numeric(14,2) NOT NULL CHECK(discount>=0 AND discount<=subtotal),
 gift_amount numeric(14,2) NOT NULL CHECK(gift_amount>=0),
 paid_amount numeric(14,2) NOT NULL CHECK(paid_amount>=0),
 CHECK(gift_amount+paid_amount=subtotal-discount),
 coupon text REFERENCES demo_coupon, created_at timestamptz NOT NULL DEFAULT now(),cancelled_at timestamptz
);
CREATE TABLE payment_attempt (
 id uuid PRIMARY KEY, owner_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
 request_key uuid NOT NULL, fingerprint text NOT NULL,
 reservation_id uuid NOT NULL REFERENCES reservation ON DELETE CASCADE,
 booking_id uuid REFERENCES booking,
 status text NOT NULL CHECK(status IN ('SUCCEEDED','FAILED')),
 amount numeric(14,2) NOT NULL CHECK(amount>=0),
 provider text NOT NULL DEFAULT 'SIMULATED' CHECK(provider='SIMULATED'),
 created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(owner_id,request_key)
);
CREATE TABLE demo_refund (
 id uuid PRIMARY KEY,booking_id uuid NOT NULL UNIQUE REFERENCES booking,
 amount numeric(14,2) NOT NULL CHECK(amount>=0),gift_amount numeric(14,2) NOT NULL CHECK(gift_amount>=0),
 status text NOT NULL DEFAULT 'SIMULATED_REFUNDED' CHECK(status='SIMULATED_REFUNDED'),created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE booking_notification (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 owner_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
 booking_id uuid NOT NULL REFERENCES booking,
 message text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),read_at timestamptz,
 UNIQUE(booking_id,message)
);
CREATE INDEX booking_owner ON booking(owner_id,created_at);
