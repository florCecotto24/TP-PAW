ALTER TABLE cars
    ADD COLUMN IF NOT EXISTS status_before_admin_pause VARCHAR(40);

ALTER TABLE cars
    ADD CONSTRAINT cars_status_before_admin_pause_check
        CHECK (status_before_admin_pause IN ('active', 'paused', 'lack_doc', 'unavailable'));
