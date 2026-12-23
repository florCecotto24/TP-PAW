import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { statusLabelKey } from './format';
import type { ReservationStatus } from './types';

// The rider's cancellation is left out: the detail and the list name that role differently on purpose.
const STATUSES: ReservationStatus[] = [
  'pending',
  'accepted',
  'started',
  'cancelled',
  'cancelled_by_owner',
  'cancelled_by_admin',
  'cancelled_due_to_missing_payment_proof',
  'finished',
];

describe.each(['es', 'en'])('reservation status labels in %s', (language) => {
  beforeAll(async () => {
    await i18n.changeLanguage(language);
  });

  afterAll(async () => {
    await i18n.changeLanguage('es');
  });

  it.each(STATUSES)('testTheDetailNamesTheStatusLikeTheList %s', (status) => {
    // 2.Act
    const shown = i18n.t(statusLabelKey(status));

    // 3.Assert
    expect(shown).toBe(i18n.t(`enum.reservation.status.${status}`));
  });

  it('testTheRiderCancellationHasALabelInTheDetail', () => {
    // 1.Arrange / 2.Act
    const key = statusLabelKey('cancelled_by_rider');

    // 3.Assert
    expect(i18n.exists(key)).toBe(true);
  });
});

describe('reservation status labels', () => {
  it('testAStartedReservationIsInProgressInEnglish', async () => {
    // 1.Arrange
    await i18n.changeLanguage('en');

    // 2.Act
    const shown = i18n.t(statusLabelKey('started'));

    // 3.Assert
    expect(shown).toBe('In progress');
    await i18n.changeLanguage('es');
  });
});
