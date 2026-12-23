import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import DetailReservationForm from './DetailReservationForm';

vi.mock('../../../session/sessionStore', async (importOriginal) => {
  const original = await importOriginal<typeof import('../../../session/sessionStore')>();
  return { ...original, sessionClient: { follow: vi.fn(), get: vi.fn() } };
});

const SEGMENTS_LINK = '/cars/9/bookable-segments';

const SEGMENT = {
  from: '2031-01-05',
  to: '2031-01-10',
  dayPrice: 95000,
  checkInTime: '10:00',
  checkOutTime: '18:00',
  location: 'Palermo',
  links: {},
};

function offer(segment: typeof SEGMENT) {
  vi.mocked(sessionClient.get).mockImplementation(
    (async () => ({ data: [segment], status: 200, page: {} })) as unknown as typeof sessionClient.get,
  );
}

function renderForm(search: string) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const view = render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[`/cars/9${search}`]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <DetailReservationForm
          bookableSegmentsLink={SEGMENTS_LINK}
          carId={9}
          carName="Fiat Cronos"
          dailyPrice={95000}
          blockReason={null}
        />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return { ...view, reloadAvailability: () => act(() => queryClient.invalidateQueries()) };
}

function hiddenValue(container: HTMLElement, name: string): string | undefined {
  return container.querySelector<HTMLInputElement>(`input[name="${name}"]`)?.value;
}

function calendarDays(container: HTMLElement): (string | null | undefined)[] {
  return ['startRange', 'endRange'].map(
    (day) => container.querySelector(`.flatpickr-day.${day}`)?.firstChild?.textContent,
  );
}

async function pickDays(first: RegExp, last: RegExp) {
  fireEvent.click(await screen.findByRole('button', { name: first }));
  fireEvent.click(screen.getByRole('button', { name: last }));
}

const NOTICE = 'Las fechas que buscaste no están disponibles para este auto. Elegí otras en el calendario.';

describe('DetailReservationForm dates from the URL', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    offer(SEGMENT);
  });

  afterEach(() => {
    cleanup();
  });

  it('testOfferedDatesArePreselected', async () => {
    // 1.Arrange / 2.Act
    const { container } = renderForm('?from=2031-01-06&until=2031-01-08');

    // 3.Assert
    await waitFor(() => expect(hiddenValue(container, 'fromDateTime')).toBe('2031-01-06T10:00'));
    expect(hiddenValue(container, 'untilDateTime')).toBe('2031-01-08T18:00');
    expect(screen.queryByText(NOTICE)).toBeNull();
  });

  it('testDatesWithADayThatIsNotOfferedAreNotPreselected', async () => {
    // 1.Arrange / 2.Act
    const { container } = renderForm('?from=2031-01-04&until=2031-01-07');

    // 3.Assert
    expect(await screen.findByText(NOTICE)).toBeVisible();
    expect(hiddenValue(container, 'fromDateTime')).toBe('');
    expect(container.querySelector('.flatpickr-day.startRange, .flatpickr-day.selected')).toBeNull();
  });

  it('testDatesNoLongerOfferedAreDroppedWhenTheAvailabilityReloads', async () => {
    // 1.Arrange
    const { container, reloadAvailability } = renderForm('?from=2031-01-06&until=2031-01-08');
    await waitFor(() => expect(hiddenValue(container, 'fromDateTime')).toBe('2031-01-06T10:00'));
    offer({ ...SEGMENT, from: '2031-01-08' });

    // 2.Act
    await reloadAvailability();

    // 3.Assert
    expect(await screen.findByText(NOTICE)).toBeVisible();
    expect(hiddenValue(container, 'fromDateTime')).toBe('');
    expect(hiddenValue(container, 'untilDateTime')).toBe('');
  });
});

describe('DetailReservationForm dates picked in the calendar', () => {
  beforeEach(async () => {
    await i18n.changeLanguage('es');
    offer(SEGMENT);
  });

  afterEach(async () => {
    cleanup();
    await i18n.changeLanguage('es');
  });

  it('testChangingTheLanguageKeepsThePickedDays', async () => {
    // 1.Arrange
    const { container } = renderForm('?from=2031-01-06&until=2031-01-08');
    await pickDays(/^7 de enero/, /^9 de enero/);

    // 2.Act
    await act(async () => {
      await i18n.changeLanguage('en');
    });

    // 3.Assert
    expect(calendarDays(container)).toEqual(['7', '9']);
    expect(hiddenValue(container, 'fromDateTime')).toBe('2031-01-07T10:00');
    expect(hiddenValue(container, 'untilDateTime')).toBe('2031-01-09T18:00');
  });

  it('testPickedDaysStillOfferedHoldWhenTheAvailabilityReloads', async () => {
    // 1.Arrange
    const { container, reloadAvailability } = renderForm('?from=2031-01-06&until=2031-01-08');
    await pickDays(/^7 de enero/, /^9 de enero/);
    offer({ ...SEGMENT, checkInTime: '11:00' });

    // 2.Act
    await reloadAvailability();

    // 3.Assert
    await waitFor(() => expect(hiddenValue(container, 'fromDateTime')).toBe('2031-01-07T11:00'));
    expect(hiddenValue(container, 'untilDateTime')).toBe('2031-01-09T18:00');
    expect(calendarDays(container)).toEqual(['7', '9']);
  });

  it('testPickedDaysNoLongerOfferedGoBackToTheOnesOfTheUrl', async () => {
    // 1.Arrange
    const { container, reloadAvailability } = renderForm('?from=2031-01-06&until=2031-01-08');
    await pickDays(/^7 de enero/, /^9 de enero/);
    offer({ ...SEGMENT, to: '2031-01-08' });

    // 2.Act
    await reloadAvailability();

    // 3.Assert
    await waitFor(() => expect(hiddenValue(container, 'fromDateTime')).toBe('2031-01-06T10:00'));
    expect(hiddenValue(container, 'untilDateTime')).toBe('2031-01-08T18:00');
    expect(calendarDays(container)).toEqual(['6', '8']);
  });
});
