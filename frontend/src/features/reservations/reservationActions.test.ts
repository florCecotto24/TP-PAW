import { describe, expect, it } from 'vitest';

import { availableActions } from './reservationActions';
import type { ReservationDto, ReservationStatus } from './types';

const NOW = new Date('2026-04-05T12:00:00Z');

function endedReservation(status: ReservationStatus, carReturned = false): ReservationDto {
  return {
    startDate: '2026-04-01T10:00:00Z',
    endDate: '2026-04-03T18:00:00Z',
    status,
    totalPrice: 100,
    carReturned,
    carReturnedAt: carReturned ? '2026-04-03T19:00:00Z' : null,
    paymentRefundRequired: false,
    createdAt: '2026-03-01T10:00:00Z',
    links: { self: '/paw-2026a-08/api/reservations/42' },
  };
}

describe('availableActions', () => {
  it.each<{ status: ReservationStatus; expected: boolean }>([
    { status: 'pending', expected: false },
    { status: 'cancelled_by_rider', expected: false },
    { status: 'accepted', expected: true },
    { status: 'started', expected: true },
    { status: 'finished', expected: true },
  ])('testRiderCanReviewAnEnded $status ReservationIs $expected', ({ status, expected }) => {
    // 1.Arrange
    const reservation = endedReservation(status);

    // 2.Act
    const actions = availableActions(reservation, 'rider', NOW);

    // 3.Assert
    expect(actions.canReview).toBe(expected);
  });

  it.each<{ status: ReservationStatus; expected: boolean }>([
    { status: 'cancelled_by_owner', expected: false },
    { status: 'finished', expected: true },
  ])('testOwnerCanReviewAReturned $status ReservationIs $expected', ({ status, expected }) => {
    // 1.Arrange
    const reservation = endedReservation(status, true);

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW);

    // 3.Assert
    expect(actions.canReview).toBe(expected);
  });
});
