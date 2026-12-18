-- F-04: a user is blocked iff a known block reason is recorded. The IS NOT NULL keeps the IN from
-- evaluating to NULL (which a CHECK accepts) for a blocked row without a reason.
ALTER TABLE users
    ADD CONSTRAINT users_block_reason_check
        CHECK ((blocked AND block_reason IS NOT NULL AND block_reason IN ('ADMIN', 'REFUND_OVERDUE'))
            OR (NOT blocked AND block_reason IS NULL));
