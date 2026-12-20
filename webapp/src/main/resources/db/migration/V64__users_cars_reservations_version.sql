-- F-49: optimistic locking. Hibernate checks and increments the version on every update of these rows, so
-- a write based on a stale copy fails (409) instead of silently overwriting a concurrent change. Existing
-- rows start at 0.
ALTER TABLE users
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE cars
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE reservations
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
