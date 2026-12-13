-- Private, account-owned favourites. Commercial inventory is not enabled by saving it.
CREATE TABLE saved_listing (
    account_id uuid NOT NULL REFERENCES account ON DELETE CASCADE,
    listing_id bigint NOT NULL REFERENCES listing ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(account_id,listing_id)
);
CREATE INDEX saved_listing_recent ON saved_listing(account_id,created_at DESC,listing_id);
