DELETE FROM password_reset_codes older
USING password_reset_codes newer
WHERE newer.user_id = older.user_id
  AND (newer.created_at > older.created_at
       OR (newer.created_at = older.created_at AND newer.id > older.id));

ALTER TABLE password_reset_codes
    ADD CONSTRAINT password_reset_codes_user_id_unique UNIQUE (user_id);
