-- F-04: record why a user is blocked, so only refund-overdue blocks clear themselves when the owner
-- uploads the missing refund receipts. Values: 'ADMIN', 'REFUND_OVERDUE'; NULL when not blocked.
-- Existing blocked rows are backfilled in V54 and the invariant is enforced in V55.
ALTER TABLE users
    ADD COLUMN block_reason VARCHAR(20);
