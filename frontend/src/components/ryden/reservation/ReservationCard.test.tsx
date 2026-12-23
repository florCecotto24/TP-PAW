import { describe, expect, it } from 'vitest';
import type { ReservationStatus } from '../../../features/reservations/types';
import { statusBadgeClass } from './ReservationCard';

const BADGE_CLASS_BY_STATUS: [ReservationStatus, string][] = [
  ['pending', 'text-bg-warning'],
  ['accepted', 'bg-success'],
  ['started', 'bg-info'],
  ['cancelled', 'bg-danger'],
  ['cancelled_by_rider', 'bg-danger'],
  ['cancelled_by_owner', 'bg-danger'],
  ['cancelled_by_admin', 'bg-danger'],
  ['cancelled_due_to_missing_payment_proof', 'bg-danger'],
  ['finished', 'bg-secondary-subtle text-secondary-emphasis'],
];

describe('statusBadgeClass', () => {
  it.each(BADGE_CLASS_BY_STATUS)('testStatusBadgeClass (%s)', (status, expected) => {
    // 2.Act
    const classes = statusBadgeClass(status);

    // 3.Assert
    expect(classes).toBe(expected);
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
