-- F-04 backfill: a blocked owner who still has an overdue refund receipt is what the refund sweep
-- blocks (same condition as ReservationJpaDao#countOverdueRefundProofsForOwner), so it gets
-- 'REFUND_OVERDUE' and keeps clearing itself; every other blocked user gets 'ADMIN'.
UPDATE users u
SET block_reason = 'REFUND_OVERDUE'
WHERE u.blocked
  AND EXISTS (
      SELECT 1
      FROM reservations r
      JOIN cars c ON c.id = r.car_id
      WHERE c.owner_id = u.id
        AND r.payment_refund_required
        AND r.payment_refund_receipt_file_id IS NULL
        AND r.refund_proof_deadline_at IS NOT NULL
        AND r.refund_proof_deadline_at < now()
        AND r.status IN ('cancelled_by_owner', 'cancelled_by_rider'));

UPDATE users
SET block_reason = 'ADMIN'
WHERE blocked
  AND block_reason IS NULL;
