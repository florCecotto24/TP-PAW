import { describe, expect, it } from 'vitest';
import type { ReservationStatus } from '../../../features/reservations/types';
import { statusBadgeClass } from './ReservationCard';

const ALL_STATUSES = Object.keys({
  pending: true,
  accepted: true,
  started: true,
  cancelled: true,
  cancelled_by_rider: true,
  cancelled_by_owner: true,
  cancelled_due_to_missing_payment_proof: true,
  finished: true,
} satisfies Record<ReservationStatus, true>) as ReservationStatus[];

const REPOINTED_BADGE_CLASSES = new Set([
  'bg-success',
  'bg-danger',
  'bg-info',
  'text-bg-warning',
  'bg-secondary-subtle',
  'text-secondary-emphasis',
]);

describe('statusBadgeClass', () => {
  it.each(ALL_STATUSES)('testStatusUsesOnlyPaletteBadgeClasses (%s)', (status) => {
    // 2.Act
    const classes = statusBadgeClass(status).split(' ');

    // 3.Assert
    expect(classes.filter((c) => !REPOINTED_BADGE_CLASSES.has(c))).toEqual([]);
  });

  it('testEachStatusGroupGetsItsOwnPill', () => {
    // 1.Arrange
    const groups: ReservationStatus[] = ['pending', 'accepted', 'started', 'cancelled', 'finished'];

    // 2.Act
    const pills = new Set(groups.map((status) => statusBadgeClass(status)));

    // 3.Assert
    expect(pills.size).toBe(groups.length);
  });
});
