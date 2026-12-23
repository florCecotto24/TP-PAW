import { cleanup, fireEvent, render, screen } from '@testing-library/react';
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

const SEGMENT_ACROSS_MONTHS: BookableSegment = { ...SEGMENTS[0], from: '2031-01-25', to: '2031-02-05' };

function renderCalendar(defaultMonth?: string, segments: BookableSegment[] = SEGMENTS) {
  return render(
    <div>
      <input id="detail_daterange" readOnly />
      <DetailReservationInlineCalendar
        segments={segments}
        selectedDates={[]}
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

  it('testShiftTabFromADayLeavesTheHiddenInputOut', () => {
    // 1.Arrange
    renderCalendar('2031-01');
    const day = screen.getByRole('button', { name: '8 de enero, $95.000 por día' });
    day.focus();

    // 2.Act
    const notPrevented = fireEvent.keyDown(day, { key: 'Tab', keyCode: 9, shiftKey: true });

    // 3.Assert
    expect(notPrevented).toBe(true);
    expect(document.activeElement).not.toBe(document.getElementById('detail_daterange'));
  });

  it('testMonthArrowsAreKeyboardButtons', () => {
    // 1.Arrange
    const { container } = renderCalendar('2031-01');
    const next = screen.getByRole('button', { name: 'Mes siguiente' });

    // 2.Act
    fireEvent.keyDown(next, { key: 'Enter', keyCode: 13 });

    // 3.Assert
    expect(next).toHaveAttribute('tabindex', '0');
    expect(screen.getByRole('button', { name: 'Mes anterior' })).toHaveAttribute('tabindex', '0');
    expect(container.querySelector('.cur-month')?.textContent?.trim().toLowerCase()).toBe('febrero');
  });

  it('testArrowRightFromTheLastDayGoesToTheNextMonth', () => {
    // 1.Arrange
    const { container } = renderCalendar('2031-01', [SEGMENT_ACROSS_MONTHS]);
    screen.getByRole('button', { name: '31 de enero, $95.000 por día' }).focus();

    // 2.Act
    fireEvent.keyDown(document.activeElement as Element, { key: 'ArrowRight', keyCode: 39 });

    // 3.Assert
    expect(container.querySelector('.cur-month')?.textContent?.trim().toLowerCase()).toBe('febrero');
    expect(document.activeElement).toHaveAttribute('aria-label', '1 de febrero, $95.000 por día');
  });
});
