-- F-51: rules the application already enforces, now also kept by the database. Structural only: the
-- production dump has no row that breaks them (no NULL email_validated, no reservation ending before it
-- starts or with a negative total, no period priced at 0 or less), so the constraints apply as they are.
ALTER TABLE users
    ALTER COLUMN email_validated SET DEFAULT FALSE;

ALTER TABLE users
    ALTER COLUMN email_validated SET NOT NULL;

ALTER TABLE reservations
    ADD CONSTRAINT reservations_period_check CHECK (end_date > start_date);

ALTER TABLE reservations
    ADD CONSTRAINT reservations_total_price_check CHECK (total_price >= 0);

ALTER TABLE car_availability
    ADD CONSTRAINT car_availability_day_price_check CHECK (day_price > 0);
