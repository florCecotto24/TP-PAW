import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../i18n';
import CarReservationCard from './ReservationCard';

function renderCard(statusKey: string) {
  return render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <CarReservationCard
        reservation={{
          statusKey,
          brand: 'Fiat',
          model: 'Cronos',
          pickupDateTime: '08/01/2027 10:00',
          returnDateTime: '11/01/2027 18:00',
          totalPrice: '$ 384.000',
        }}
        to="/reservations/1"
      />
    </MemoryRouter>,
  );
}

describe('CarReservationCard', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testStartedBadgeUsesDarkText', () => {
    // 1.Arrange / 2.Act
    renderCard('started');

    // 3.Assert
    expect(screen.getByText(i18n.t('enum.reservation.status.started'))).toHaveClass('bg-info', 'text-dark');
  });
});
