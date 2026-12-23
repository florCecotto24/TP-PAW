-- A reservation cancelled because an administrator paused the car: until now it was stored as cancelled_by_owner.
-- The rows cancelled before this one keep that status: nothing recorded who cancelled them.
ALTER TABLE reservations DROP CONSTRAINT IF EXISTS reservations_status_check;

ALTER TABLE reservations ADD CONSTRAINT reservations_status_check
    CHECK (status IN (
        'pending',
        'accepted',
        'started',
        'cancelled',
        'cancelled_by_rider',
        'cancelled_by_owner',
        'cancelled_by_admin',
        'cancelled_due_to_missing_payment_proof',
        'finished'
    ));
