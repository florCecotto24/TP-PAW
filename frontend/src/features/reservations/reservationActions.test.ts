import { describe, expect, it } from 'vitest';

import { apiBasePath } from '../../api/uri';
import { availableActions, cancelRefundNotice, sideOf, visibleDeadlines } from './reservationActions';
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

describe('availableActions canCancel', () => {
  it.each<{ status: ReservationStatus; startDate: string; hasPaymentReceipt: boolean; expected: boolean }>([
    { status: 'pending', startDate: '2026-04-10T10:00:00Z', hasPaymentReceipt: false, expected: true },
    { status: 'pending', startDate: '2026-04-10T10:00:00Z', hasPaymentReceipt: true, expected: false },
    { status: 'accepted', startDate: '2026-04-10T10:00:00Z', hasPaymentReceipt: true, expected: true },
    { status: 'accepted', startDate: '2026-04-01T10:00:00Z', hasPaymentReceipt: true, expected: false },
    { status: 'started', startDate: '2026-04-01T10:00:00Z', hasPaymentReceipt: true, expected: false },
    { status: 'cancelled_by_owner', startDate: '2026-04-10T10:00:00Z', hasPaymentReceipt: false, expected: false },
  ])(
    'testAParticipantCanCancelA $status Reservation StartingOn $startDate WithReceipt $hasPaymentReceipt Is $expected',
    ({ status, startDate, hasPaymentReceipt, expected }) => {
      // 1.Arrange
      const reservation = { ...endedReservation(status), startDate, hasPaymentReceipt };

      // 2.Act
      const actions = availableActions(reservation, 'owner', NOW);

      // 3.Assert
      expect(actions.canCancel).toBe(expected);
    },
  );
});

describe('availableActions canEditDates', () => {
  it.each<{ status: ReservationStatus; hasPaymentReceipt: boolean; paymentProofDeadlineAt: string | null; expected: boolean }>([
    { status: 'pending', hasPaymentReceipt: false, paymentProofDeadlineAt: '2026-04-06T12:00:00Z', expected: true },
    { status: 'pending', hasPaymentReceipt: false, paymentProofDeadlineAt: null, expected: true },
    { status: 'pending', hasPaymentReceipt: true, paymentProofDeadlineAt: '2026-04-06T12:00:00Z', expected: false },
    { status: 'pending', hasPaymentReceipt: false, paymentProofDeadlineAt: '2026-04-05T11:00:00Z', expected: false },
    { status: 'accepted', hasPaymentReceipt: true, paymentProofDeadlineAt: '2026-04-06T12:00:00Z', expected: false },
  ])(
    'testTheRiderCanEditTheDatesOfA $status Reservation WithReceipt $hasPaymentReceipt AndDeadline $paymentProofDeadlineAt Is $expected',
    ({ status, hasPaymentReceipt, paymentProofDeadlineAt, expected }) => {
      // 1.Arrange
      const reservation = { ...endedReservation(status), hasPaymentReceipt, paymentProofDeadlineAt };

      // 2.Act
      const actions = availableActions(reservation, 'rider', NOW);

      // 3.Assert
      expect(actions.canEditDates).toBe(expected);
    },
  );

  it('testTheOwnerCannotEditTheDates', () => {
    // 1.Arrange
    const reservation = { ...endedReservation('pending'), hasPaymentReceipt: false };

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW);

    // 3.Assert
    expect(actions.canEditDates).toBe(false);
  });
});

describe('visibleDeadlines', () => {
  const DEADLINES = {
    paymentProofDeadlineAt: '2026-04-02T10:00:00Z',
    refundProofDeadlineAt: '2026-04-06T10:00:00Z',
  };

  it.each<{ status: ReservationStatus; hasPaymentReceipt: boolean; expected: boolean }>([
    { status: 'pending', hasPaymentReceipt: false, expected: true },
    { status: 'accepted', hasPaymentReceipt: true, expected: false },
    { status: 'cancelled_by_rider', hasPaymentReceipt: false, expected: false },
    { status: 'cancelled_due_to_missing_payment_proof', hasPaymentReceipt: false, expected: false },
  ])('testThePaymentDeadlineOfA $status ReservationWithReceipt $hasPaymentReceipt IsShown $expected', (row) => {
    // 1.Arrange
    const reservation = {
      ...endedReservation(row.status),
      ...DEADLINES,
      hasPaymentReceipt: row.hasPaymentReceipt,
    };

    // 2.Act
    const deadlines = visibleDeadlines(reservation);

    // 3.Assert
    expect(deadlines.payment).toBe(row.expected);
  });

  it.each<{ status: ReservationStatus; paymentRefundRequired: boolean; hasRefundReceipt: boolean; expected: boolean }>([
    { status: 'cancelled_by_owner', paymentRefundRequired: true, hasRefundReceipt: false, expected: true },
    { status: 'cancelled_by_rider', paymentRefundRequired: true, hasRefundReceipt: false, expected: true },
    { status: 'cancelled_by_owner', paymentRefundRequired: true, hasRefundReceipt: true, expected: false },
    { status: 'cancelled_by_rider', paymentRefundRequired: false, hasRefundReceipt: false, expected: false },
    { status: 'accepted', paymentRefundRequired: false, hasRefundReceipt: false, expected: false },
  ])(
    'testTheRefundDeadlineOfA $status ReservationOwed $paymentRefundRequired Refunded $hasRefundReceipt IsShown $expected',
    (row) => {
      // 1.Arrange
      const reservation = {
        ...endedReservation(row.status),
        ...DEADLINES,
        hasPaymentReceipt: true,
        paymentRefundRequired: row.paymentRefundRequired,
        hasRefundReceipt: row.hasRefundReceipt,
      };

      // 2.Act
      const deadlines = visibleDeadlines(reservation);

      // 3.Assert
      expect(deadlines.refund).toBe(row.expected);
    },
  );
});

describe('cancelRefundNotice', () => {
  it.each<{ side: 'rider' | 'owner'; hasPaymentReceipt: boolean; expected: 'rider' | 'owner' | null }>([
    { side: 'rider', hasPaymentReceipt: true, expected: 'rider' },
    { side: 'owner', hasPaymentReceipt: true, expected: 'owner' },
    { side: 'rider', hasPaymentReceipt: false, expected: null },
    { side: 'owner', hasPaymentReceipt: false, expected: null },
  ])('testTheCancelDialogWarnsThe $side AboutTheRefundOnlyIfPaid $hasPaymentReceipt', ({ side, hasPaymentReceipt, expected }) => {
    // 1.Arrange
    const reservation = { ...endedReservation('accepted'), hasPaymentReceipt };

    // 2.Act
    const notice = cancelRefundNotice(reservation, side);

    // 3.Assert
    expect(notice).toBe(expected);
  });
});

describe('sideOf', () => {
  it('testTheSideComesFromComparingUrisWhateverTheirForm', () => {
    // 1.Arrange — the session keeps a relative URN; the reservation links are absolute
    const reservation = {
      ...endedReservation('accepted'),
      links: {
        self: `http://localhost${apiBasePath()}/reservations/42`,
        rider: `http://localhost${apiBasePath()}/users/5`,
        owner: `http://localhost${apiBasePath()}/users/15`,
      },
    } as ReservationDto;

    // 2.Act / 3.Assert — user 1 is neither, even if "15" ends in a 5
    expect(sideOf(reservation, '/users/5')).toBe('rider');
    expect(sideOf(reservation, '/users/15')).toBe('owner');
    expect(sideOf(reservation, '/users/1')).toBe('none');
  });
});
