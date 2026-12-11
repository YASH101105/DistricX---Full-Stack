CREATE TABLE operations_audit (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,actor_id uuid REFERENCES account ON DELETE SET NULL,
 action text NOT NULL,target text NOT NULL,created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE support_case (
 id uuid PRIMARY KEY,owner_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
 booking_id uuid NOT NULL REFERENCES booking,
 subject text NOT NULL,body text NOT NULL,status text NOT NULL DEFAULT 'OPEN' CHECK(status IN ('OPEN','RESOLVED')),
 response text,agent_id uuid REFERENCES account ON DELETE SET NULL,
 created_at timestamptz NOT NULL DEFAULT now(),updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE booking_review (
 booking_id uuid PRIMARY KEY REFERENCES booking,owner_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
 rating integer NOT NULL CHECK(rating BETWEEN 1 AND 5),body text NOT NULL,
 hidden boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL DEFAULT now()
);
