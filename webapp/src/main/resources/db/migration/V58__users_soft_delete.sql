-- F-06: deleting an account no longer removes the users row. The row stays, anonymized, with
-- deleted_at set, because reservations, reviews, chat messages and cars still point to it.
-- Structural change only: no row is deleted yet, so there is nothing to backfill.
ALTER TABLE users
    ADD COLUMN deleted_at TIMESTAMPTZ;

-- F-06: the rows a user shares with other people (cars, reservations, chat messages, uploaded
-- files) must never disappear with them, so a physical DELETE of such a user now fails instead of
-- cascading. The user's private rows (OTP codes, favorites) keep ON DELETE CASCADE and
-- users.role_assigned_by keeps ON DELETE SET NULL.
-- The scripts never named these foreign keys, so each one is looked up by table and column, not by
-- name, and replaced by a single foreign key with a known name.
DO $$
DECLARE
    target RECORD;
    fk RECORD;
BEGIN
    FOR target IN
        SELECT *
        FROM (VALUES ('cars', 'owner_id', 'fk_cars_owner_id'),
                     ('reservations', 'rider_id', 'fk_reservations_rider_id'),
                     ('reservation_messages', 'sender_user_id', 'fk_reservation_messages_sender_user_id'),
                     ('stored_files', 'uploader_user_id', 'fk_stored_files_uploader_user_id'))
            AS t(table_name, column_name, constraint_name)
    LOOP
        FOR fk IN
            SELECT c.conname
            FROM pg_constraint c
            JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
            WHERE c.contype = 'f'
              AND c.conrelid = format('%I', target.table_name)::regclass
              AND c.confrelid = 'users'::regclass
              AND array_length(c.conkey, 1) = 1
              AND a.attname = target.column_name
        LOOP
            EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', target.table_name, fk.conname);
        END LOOP;
        EXECUTE format(
                'ALTER TABLE %I ADD CONSTRAINT %I FOREIGN KEY (%I) REFERENCES users(id) ON DELETE RESTRICT',
                target.table_name, target.constraint_name, target.column_name);
    END LOOP;
END $$;
