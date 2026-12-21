import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../i18n';
import type { BookableSegment } from '../detailReservationFormLogic';
import DetailReservationInlineCalendar from './DetailReservationInlineCalendar';

const SEGMENTS: BookableSegment[] = [
  {
    from: '2031-01-01',
    to: '2031-01-10',
    dayPrice: 95000,
    checkInTime: '10:00',
    checkOutTime: '18:00',
    location: 'Av. Santa Fe 3200, Palermo',
  },
];

function renderCalendar(defaultMonth?: string) {
  return render(
    <div>
      <input id="detail_daterange" readOnly />
      <DetailReservationInlineCalendar
        segments={SEGMENTS}
        defaultDates={[]}
        defaultMonth={defaultMonth}
        locale="es"
        onChange={() => undefined}
      />
    </div>,
  );
}

describe('DetailReservationInlineCalendar', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testFlexMonthOpensThatMonth', () => {
    // 1.Arrange / 2.Act
    const { container } = renderCalendar('2031-01');

    // 3.Assert
    expect(container.querySelector('.cur-month')?.textContent?.trim().toLowerCase()).toBe('enero');
    expect(container.querySelector<HTMLInputElement>('.cur-year')?.value).toBe('2031');
  });

  it('testDayShowsCompactPrice', () => {
    // 1.Arrange / 2.Act
    renderCalendar('2031-01');

    // 3.Assert
    const day = screen.getByLabelText('8 de enero, $95.000 por día');
    expect(day.querySelector('.fp-day-price')?.textContent).toBe('$95k');
  });

  it('testBookableDayIsANamedButton', () => {
    // 1.Arrange / 2.Act
    renderCalendar('2031-01');

    // 3.Assert
    const day = screen.getByRole('button', { name: '8 de enero, $95.000 por día' });
    expect(day).not.toHaveAttribute('aria-disabled');
  });

  it('testUnavailableDayIsADisabledButton', () => {
    // 1.Arrange / 2.Act
    renderCalendar('2031-01');

    // 3.Assert
    const day = screen.getByRole('button', { name: '15 de enero, no disponible' });
    expect(day).toHaveAttribute('aria-disabled', 'true');
  });
});
