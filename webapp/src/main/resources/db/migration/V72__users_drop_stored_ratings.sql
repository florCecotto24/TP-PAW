-- The averages of a user are computed from reviews when they are read; nothing read these copies.
ALTER TABLE users
    DROP COLUMN IF EXISTS rating_as_rider,
    DROP COLUMN IF EXISTS rating_as_owner;
