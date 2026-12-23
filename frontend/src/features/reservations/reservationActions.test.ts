import { describe, expect, it } from 'vitest';

import { apiBasePath } from '../../api/uri';
import {
  availableActions,
  cancelRefundNotice,
  isOwnerReviewWindowOpen,
  isRiderReviewWindowOpen,
  reservationPeriodEnded,
  sideOf,
  visibleDeadlines,
} from './reservationActions';
import type { ReservationDto, ReservationStatus } from './types';

const NOW = new Date('2026-04-05T12:00:00Z');
const REVIEW_DAYS = 15;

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
    const actions = availableActions(reservation, 'rider', NOW, REVIEW_DAYS);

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
    const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canReview).toBe(expected);
  });
});

function upcomingReservation(status: ReservationStatus, hasPaymentReceipt = false): ReservationDto {
  return {
    ...endedReservation(status),
    startDate: '2026-04-10T10:00:00Z',
    endDate: '2026-04-12T18:00:00Z',
    hasPaymentReceipt,
  };
}

describe('availableActions cancel and edit rules', () => {
  it.each<{ status: ReservationStatus; hasPaymentReceipt: boolean; expected: boolean }>([
    { status: 'pending', hasPaymentReceipt: false, expected: true },
    { status: 'pending', hasPaymentReceipt: true, expected: false },
    { status: 'accepted', hasPaymentReceipt: true, expected: true },
    { status: 'started', hasPaymentReceipt: true, expected: false },
    { status: 'cancelled_by_owner', hasPaymentReceipt: false, expected: false },
  ])(
    'testRiderCanCancelAn upcoming $status reservation with receipt $hasPaymentReceipt is $expected',
    ({ status, hasPaymentReceipt, expected }) => {
      // 1.Arrange
      const reservation = upcomingReservation(status, hasPaymentReceipt);

      // 2.Act
      const actions = availableActions(reservation, 'rider', NOW, REVIEW_DAYS);

      // 3.Assert
      expect(actions.canCancel).toBe(expected);
    },
  );

  it('testAnAcceptedReservationCannotBeCancelledOncePickupStarted', () => {
    // 1.Arrange
    const reservation = endedReservation('accepted');

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canCancel).toBe(false);
  });

  it('testSomeoneOutsideTheReservationCannotCancelIt', () => {
    // 1.Arrange
    const reservation = upcomingReservation('pending');

    // 2.Act
    const actions = availableActions(reservation, 'none', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canCancel).toBe(false);
  });

  it.each<{ hasPaymentReceipt: boolean; expected: boolean }>([
    { hasPaymentReceipt: false, expected: true },
    { hasPaymentReceipt: true, expected: false },
  ])('testRiderEditsTheDatesOfAPendingReservationWithReceipt $hasPaymentReceipt is $expected', ({ hasPaymentReceipt, expected }) => {
    // 1.Arrange
    const reservation = upcomingReservation('pending', hasPaymentReceipt);

    // 2.Act
    const actions = availableActions(reservation, 'rider', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canEditDates).toBe(expected);
  });

  it('testTheOwnerCannotEditTheDates', () => {
    // 1.Arrange
    const reservation = upcomingReservation('pending');

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canEditDates).toBe(false);
  });
});

describe('availableActions receipt rules', () => {
  it.each<{ status: ReservationStatus; expected: boolean }>([
    { status: 'pending', expected: true },
    { status: 'accepted', expected: false },
  ])('testRiderUploadsThePaymentReceiptOfA $status reservation is $expected', ({ status, expected }) => {
    // 1.Arrange
    const reservation = upcomingReservation(status);

    // 2.Act
    const actions = availableActions(reservation, 'rider', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canUploadPayment).toBe(expected);
  });

  it('testRiderUploadsAgainWhenThePaymentWasNotConfirmed', () => {
    // 1.Arrange — the receipt is stored but the reservation is still pending
    const reservation = upcomingReservation('pending', true);

    // 2.Act
    const actions = availableActions(reservation, 'rider', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canUploadPayment).toBe(true);
  });

  it.each<{ status: ReservationStatus; refundRequired: boolean; hasRefundReceipt: boolean; expected: boolean }>([
    { status: 'cancelled_by_rider', refundRequired: true, hasRefundReceipt: false, expected: true },
    { status: 'cancelled_by_owner', refundRequired: true, hasRefundReceipt: false, expected: true },
    { status: 'cancelled_by_admin', refundRequired: true, hasRefundReceipt: false, expected: true },
    { status: 'cancelled_by_admin', refundRequired: false, hasRefundReceipt: false, expected: false },
    { status: 'cancelled_by_owner', refundRequired: true, hasRefundReceipt: true, expected: false },
    { status: 'cancelled_by_owner', refundRequired: false, hasRefundReceipt: false, expected: false },
    { status: 'cancelled_due_to_missing_payment_proof', refundRequired: true, hasRefundReceipt: false, expected: false },
  ])(
    'testOwnerUploadsTheRefundReceiptOfA $status reservation owing $refundRequired with receipt $hasRefundReceipt is $expected',
    ({ status, refundRequired, hasRefundReceipt, expected }) => {
      // 1.Arrange
      const reservation = { ...endedReservation(status), paymentRefundRequired: refundRequired, hasRefundReceipt };

      // 2.Act
      const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

      // 3.Assert
      expect(actions.canUploadRefund).toBe(expected);
    },
  );
});

describe('availableActions return rule', () => {
  it.each<{ status: ReservationStatus; expected: boolean }>([
    { status: 'accepted', expected: true },
    { status: 'started', expected: true },
    { status: 'finished', expected: true },
    { status: 'cancelled_by_owner', expected: false },
  ])('testOwnerMarksAnEnded $status reservation returned is $expected', ({ status, expected }) => {
    // 1.Arrange
    const reservation = endedReservation(status);

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canMarkReturned).toBe(expected);
  });

  it('testOwnerCannotMarkReturnedBeforeTheEnd', () => {
    // 1.Arrange
    const reservation = upcomingReservation('started');

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canMarkReturned).toBe(false);
  });

  it('testOwnerCannotMarkReturnedTwice', () => {
    // 1.Arrange
    const reservation = endedReservation('finished', true);

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

    // 3.Assert
    expect(actions.canMarkReturned).toBe(false);
  });
});

describe('review windows', () => {
  it.each<{ now: string; expected: boolean }>([
    { now: '2026-04-03T17:59:59Z', expected: false },
    { now: '2026-04-03T18:00:01Z', expected: true },
  ])('testThePeriodEndedAt $now is $expected', ({ now, expected }) => {
    // 1.Arrange
    const reservation = { endDate: '2026-04-03T18:00:00Z' };

    // 2.Act
    const ended = reservationPeriodEnded(reservation, new Date(now));

    // 3.Assert
    expect(ended).toBe(expected);
  });

  it.each<{ now: string; expected: boolean }>([
    { now: '2026-04-18T17:59:59Z', expected: true },
    { now: '2026-04-18T18:00:00Z', expected: false },
  ])('testTheRiderWindowAt $now is $expected', ({ now, expected }) => {
    // 1.Arrange — REVIEW_DAYS after the end
    const reservation = { endDate: '2026-04-03T18:00:00Z' };

    // 2.Act
    const open = isRiderReviewWindowOpen(reservation, new Date(now), REVIEW_DAYS);

    // 3.Assert
    expect(open).toBe(expected);
  });

  it('testTheOwnerWindowStartsWhenTheCarWasReturned', () => {
    // 1.Arrange — returned two days late; the window counts from the return
    const reservation = { endDate: '2026-04-03T18:00:00Z', carReturnedAt: '2026-04-05T18:00:00Z' };

    // 2.Act
    const open = isOwnerReviewWindowOpen(reservation, new Date('2026-04-19T18:00:00Z'), REVIEW_DAYS);

    // 3.Assert
    expect(open).toBe(true);
  });

  it('testTheOwnerWindowCountsFromTheEndWithoutAReturn', () => {
    // 1.Arrange
    const reservation = { endDate: '2026-04-03T18:00:00Z', carReturnedAt: null };

    // 2.Act
    const open = isOwnerReviewWindowOpen(reservation, new Date('2026-04-19T18:00:00Z'), REVIEW_DAYS);

    // 3.Assert
    expect(open).toBe(false);
  });

  it('testAWindowOfNoDaysNeverCloses', () => {
    // 1.Arrange
    const reservation = { endDate: '2020-01-01T00:00:00Z' };

    // 2.Act
    const open = isRiderReviewWindowOpen(reservation, NOW, 0);

    // 3.Assert
    expect(open).toBe(true);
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
      const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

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
      const actions = availableActions(reservation, 'rider', NOW, REVIEW_DAYS);

      // 3.Assert
      expect(actions.canEditDates).toBe(expected);
    },
  );

  it('testTheOwnerCannotEditTheDates', () => {
    // 1.Arrange
    const reservation = { ...endedReservation('pending'), hasPaymentReceipt: false };

    // 2.Act
    const actions = availableActions(reservation, 'owner', NOW, REVIEW_DAYS);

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
    { status: 'cancelled_by_admin', paymentRefundRequired: true, hasRefundReceipt: false, expected: true },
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
  it.each<{ userUri: string; expected: ReturnType<typeof sideOf> }>([
    { userUri: '/users/5', expected: 'rider' },
    { userUri: '/users/15', expected: 'owner' },
    { userUri: '/users/1', expected: 'none' },
  ])('testTheSideOf $userUri ComesFromComparingUrisWhateverTheirForm', ({ userUri, expected }) => {
    // 1.Arrange — the session keeps a relative URN; the reservation links are absolute
    const reservation = {
      ...endedReservation('accepted'),
      links: {
        self: `http://localhost${apiBasePath()}/reservations/42`,
        rider: `http://localhost${apiBasePath()}/users/5`,
        owner: `http://localhost${apiBasePath()}/users/15`,
      },
    } as ReservationDto;

    // 2.Act
    const side = sideOf(reservation, userUri);

    // 3.Assert — user 1 is neither, even if "15" ends in a 5
    expect(side).toBe(expected);
  });
});
