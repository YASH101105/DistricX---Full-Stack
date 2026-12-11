CREATE TABLE app_role (name text PRIMARY KEY, permission text NOT NULL UNIQUE);
INSERT INTO app_role VALUES
('CUSTOMER','book:own'),('EVENT_ORGANIZER','event:manage-own'),
('CINEMA_MANAGER','cinema:manage-own'),('RESTAURANT_MANAGER','restaurant:manage-own'),
('SPORTS_VENUE_MANAGER','sports:manage-own'),('TICKET_VERIFIER','ticket:redeem'),
('SUPPORT_AGENT','support:resolve'),('ADMIN','platform:admin'),('SUPER_ADMIN','role:assign');
CREATE TABLE account (
 id uuid PRIMARY KEY, email text NOT NULL UNIQUE CHECK(email=lower(email)),
 display_name text NOT NULL, password_hash text, google_subject text UNIQUE,
 verified boolean NOT NULL DEFAULT false, marketing boolean NOT NULL DEFAULT false,
 category text CHECK(category IN ('MOVIES','EVENTS','DINING','SPORTS')),
 role text NOT NULL DEFAULT 'CUSTOMER' REFERENCES app_role(name),
 CHECK(password_hash IS NOT NULL OR google_subject IS NOT NULL)
);
CREATE TABLE favourite_city (
 account_id uuid REFERENCES account ON DELETE CASCADE, city_id bigint REFERENCES city,
 PRIMARY KEY(account_id, city_id)
);
CREATE TABLE login_session (
 id uuid PRIMARY KEY, account_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
 refresh_digest text NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 expires_at timestamptz NOT NULL, revoked boolean NOT NULL DEFAULT false
);
CREATE INDEX login_session_owner ON login_session(account_id);
CREATE TABLE account_challenge (
 account_id uuid REFERENCES account ON DELETE CASCADE,
 purpose text CHECK(purpose IN ('verify','reset')), digest text NOT NULL UNIQUE,
 expires_at timestamptz NOT NULL, PRIMARY KEY(account_id,purpose)
);
CREATE TABLE auth_throttle (
 bucket text PRIMARY KEY, hits integer NOT NULL, until_at timestamptz NOT NULL
);
CREATE INDEX auth_throttle_expiry ON auth_throttle(until_at);
