import { readFileSync } from 'node:fs';
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import * as api from './api';
import * as browseApi from '../browse/api';
import AvailabilityManager from './AvailabilityManager';
import type { AvailabilityDto, CarDto, OfferedStretchDto } from './types';

vi.mock('./api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api')>();
  return {
    ...actual,
    fetchOfferedStretches: vi.fn(),
    fetchAvailability: vi.fn(),
    fetchNeighborhoods: vi.fn(),
    updateAvailability: vi.fn(),
    withdrawStretch: vi.fn(),
  };
});

vi.mock('../browse/api', () => ({ fetchPriceMarketInsight: vi.fn() }));

const CAR = {
  status: 'active',
  links: { self: '/cars/7', availabilities: '/cars/7/availabilities' },
} as unknown as CarDto;

// A stretch of the month view: its own dates and the public location, without the street number.
const STRETCH: OfferedStretchDto = {
  from: '2030-08-16',
  to: '2030-08-31',
  dayPrice: 100,
  location: 'Av. Corrientes, Palermo',
  checkInTime: '10:00',
  checkOutTime: '20:00',
  links: { availability: '/cars/7/availabilities/3', car: '/cars/7', neighborhood: '/neighborhoods/1' },
};

// The stored period the stretch comes from: longer, with the full pickup address.
const PERIOD: AvailabilityDto = {
  startDate: '2030-08-01',
  endDate: '2030-08-31',
  dayPrice: 100,
  startPointStreet: 'Av. Corrientes',
  startPointNumber: '1234',
  checkInTime: '10:00',
  checkOutTime: '20:00',
  kind: 'offered',
  links: { self: '/cars/7/availabilities/3', car: '/cars/7', neighborhood: '/neighborhoods/1' },
};

function ok<T>(data: T) {
  return { data, status: 200, page: {}, location: null, headers: new Headers() };
}

function renderManager(initialEntry: string, onChanged?: () => void, car: CarDto = CAR, blocked = false) {
  const router = createMemoryRouter([
    { path: '/my-cars', element: null },
    { path: '/my-cars/:id', element: <AvailabilityManager car={car} blocked={blocked} onChanged={onChanged} /> },
  ], {
    initialEntries: ['/my-cars', initialEntry],
  });
  const view = render(<RouterProvider router={router} />);
  return { ...view, router };
}

// A second stretch of the same month, earlier and at another price.
const EARLY_STRETCH: OfferedStretchDto = {
  ...STRETCH,
  from: '2030-08-05',
  to: '2030-08-09',
  dayPrice: 250,
  links: { ...STRETCH.links, availability: '/cars/7/availabilities/4' },
};

async function findDay(container: HTMLElement, day: number) {
  return waitFor(() => {
    const el = Array.from(
      container.querySelectorAll<HTMLElement>('.owner-cal-readonly .flatpickr-day:not(.prevMonthDay, .nextMonthDay, .flatpickr-disabled)'),
    ).find((d) => d.firstChild?.textContent === String(day));
    if (!el) throw new Error(`day ${day} is not available yet`);
    return el;
  });
}

// jsdom clicks through `pointer-events: none`; a mouse does not.
function mouseClick(el: HTMLElement) {
  if (getComputedStyle(el).pointerEvents !== 'none') fireEvent.click(el);
}

const highlightedCard = (container: HTMLElement) => container.querySelector('[aria-current="true"]');

const monthHeader = () => screen.getByText(/\d{4}/, { selector: '#availMonth' }).textContent;

describe('AvailabilityManager', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([STRETCH]);
    vi.mocked(api.fetchAvailability).mockResolvedValue(ok(PERIOD));
    vi.mocked(api.fetchNeighborhoods).mockResolvedValue(ok([]));
    vi.mocked(browseApi.fetchPriceMarketInsight).mockResolvedValue(ok(undefined));
    // The fake server only accepts withdrawing the stretch's own days.
    vi.mocked(api.withdrawStretch).mockImplementation(async (_car, stretch) => {
      if (stretch !== STRETCH) throw new Error('unexpected withdrawal');
      return ok({ ...PERIOD, kind: 'withdrawn' });
    });
  });

  afterEach(() => {
    cleanup();
  });

  it('testNextMonthMovesTheCalendarToTheFollowingMonth', async () => {
    // 1.Arrange
    const { container } = renderManager('/my-cars/7?month=2030-08');
    await waitFor(() => expect(monthHeader()).toBe('Agosto 2030'));
    const calendarMonth = () => container.querySelector<HTMLSelectElement>('select.flatpickr-monthDropdown-months')?.value;
    await waitFor(() => expect(calendarMonth()).toBe('7'));

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('owner.availability.nextMonth') }));

    // 3.Assert — the header and the calendar both show the next month
    await waitFor(() => expect(monthHeader()).toBe('Septiembre 2030'));
    await waitFor(() => expect(calendarMonth()).toBe('8'));
  });

  it('testMonthComesFromTheUrl', async () => {
    // 1.Arrange / 2.Act
    renderManager('/my-cars/7?month=2030-08');

    // 3.Assert
    await waitFor(() => expect(monthHeader()).toBe('Agosto 2030'));
  });

  it('testInvalidMonthInTheUrlShowsTheCurrentMonth', async () => {
    // 1.Arrange
    const { unmount } = renderManager('/my-cars/7');
    await waitFor(() => expect(monthHeader()).toMatch(/\d{4}/));
    const current = monthHeader();
    unmount();

    // 2.Act
    renderManager('/my-cars/7?month=2030-13');

    // 3.Assert
    await waitFor(() => expect(monthHeader()).toBe(current));
  });

  it('testChangingTheMonthWithTheCalendarKeyboardMovesTheHeader', async () => {
    // 1.Arrange
    const { container } = renderManager('/my-cars/7?month=2030-08');
    await waitFor(() => expect(monthHeader()).toBe('Agosto 2030'));
    const day = await findDay(container, 20);

    // 2.Act
    fireEvent.keyDown(day, { key: 'ArrowRight', keyCode: 39, ctrlKey: true });

    // 3.Assert
    await waitFor(() => expect(monthHeader()).toBe('Septiembre 2030'));
  });

  it('testBackAfterChangingTheMonthReturnsToThePreviousMonth', async () => {
    // 1.Arrange
    const { router } = renderManager('/my-cars/7?month=2030-08');
    await waitFor(() => expect(monthHeader()).toBe('Agosto 2030'));
    fireEvent.click(screen.getByRole('button', { name: i18n.t('owner.availability.nextMonth') }));
    await waitFor(() => expect(monthHeader()).toBe('Septiembre 2030'));

    // 2.Act
    await act(async () => {
      await router.navigate(-1);
    });

    // 3.Assert
    await waitFor(() => expect(monthHeader()).toBe('Agosto 2030'));
  });

  it('testEachMonthShowsItsOwnStretches', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValueOnce([
      STRETCH,
      { ...EARLY_STRETCH, from: '2030-09-03', to: '2030-09-04' },
    ]).mockRejectedValue(new Error('asked again'));
    renderManager('/my-cars/7?month=2030-08');
    await screen.findByText(/100/, { selector: '.manage-period-card span' });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('owner.availability.nextMonth') }));

    // 3.Assert — September comes from the first answer: asking again would show an error
    expect(await screen.findByText(/250/, { selector: '.manage-period-card span' })).toBeInTheDocument();
    expect(screen.queryByText(/100/, { selector: '.manage-period-card span' })).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('testClickingADayHighlightsTheCardOfItsPeriod', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([EARLY_STRETCH, STRETCH]);
    const style = document.head.appendChild(document.createElement('style'));
    style.textContent = readFileSync('src/styles/components/calendars-and-panels.css', 'utf8');
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 6);

    // 2.Act
    mouseClick(day);
    style.remove();

    // 3.Assert
    expect(highlightedCard(container)).toHaveTextContent('250');
  });

  it('testNoDayLooksChosenBeforeTheFirstClick', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([{ ...STRETCH, from: '2030-08-01' }]);

    // 2.Act
    const { container } = renderManager('/my-cars/7?month=2030-08');

    // 3.Assert
    expect(await findDay(container, 1)).not.toHaveClass('selected');
  });

  it('testTabReachesOnlyTheFirstDayWithAPeriod', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([STRETCH, EARLY_STRETCH]);

    // 2.Act
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const firstDay = await findDay(container, 5);

    // 3.Assert
    expect(Array.from(container.querySelectorAll('.owner-cal-readonly .flatpickr-day[tabindex="0"]'))).toEqual([firstDay]);
  });

  it.each([
    ['Enter', 13],
    ['Space', 32],
  ])('test%sOnADayHighlightsTheCardOfItsPeriod', async (name, keyCode) => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([EARLY_STRETCH, STRETCH]);
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 20);
    day.focus();

    // 2.Act
    fireEvent.keyDown(day, { key: name === 'Space' ? ' ' : name, keyCode });

    // 3.Assert
    expect(highlightedCard(container)).toHaveTextContent('100');
  });

  it('testChoosingADayWithTheKeyboardKeepsTheFocusOnIt', async () => {
    // 1.Arrange
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 20);
    day.focus();

    // 2.Act
    fireEvent.keyDown(day, { key: 'Enter', keyCode: 13 });

    // 3.Assert
    expect(await findDay(container, 20)).toHaveFocus();
  });

  it('testAnArrowWithNoDayToGoToLeavesTheFocusWhereItIs', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([EARLY_STRETCH]);
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 5);
    day.focus();

    // 2.Act
    fireEvent.keyDown(day, { key: 'ArrowDown', keyCode: 40 });

    // 3.Assert
    expect(await findDay(container, 5)).toHaveFocus();
  });

  it('testAnArrowMovesTheFocusToTheNextDayOfThePeriod', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([EARLY_STRETCH]);
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 5);
    day.focus();

    // 2.Act
    fireEvent.keyDown(day, { key: 'ArrowRight', keyCode: 39 });

    // 3.Assert
    expect(await findDay(container, 6)).toHaveFocus();
  });

  it('testAnArrowJumpsTheGapToTheNextPeriod', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([EARLY_STRETCH, STRETCH]);
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 9);
    day.focus();

    // 2.Act
    fireEvent.keyDown(day, { key: 'ArrowRight', keyCode: 39 });

    // 3.Assert
    expect(await findDay(container, 16)).toHaveFocus();
  });

  it('testShiftTabCanLeaveTheCalendar', async () => {
    // 1.Arrange
    const { container } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 20);
    day.focus();

    // 2.Act
    const browserMovesTheFocus = fireEvent.keyDown(day, { key: 'Tab', keyCode: 9, shiftKey: true });

    // 3.Assert
    expect(browserMovesTheFocus).toBe(true);
  });

  it('testEditFillsTheFormWithTheStoredPeriodNotTheStretch', async () => {
    // 1.Arrange
    renderManager('/my-cars/7?month=2030-08');

    // 2.Act
    fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));

    // 3.Assert — street and number of the stored period, and a note that it is longer than the stretch
    await waitFor(() => expect(screen.getByLabelText('Calle (punto de entrega)')).toHaveValue('Av. Corrientes'));
    expect(screen.getByLabelText('Número')).toHaveValue('1234');
    expect(screen.getByRole('note')).toHaveTextContent('Este tramo es parte de un período');
  });

  const editTitle = () => screen.queryByRole('heading', { name: i18n.t('owner.availability.editTitle') });

  it('testThePeriodOfTheUrlOpensItsForm', async () => {
    // 1.Arrange / 2.Act — the period is of another month than the one on screen
    renderManager('/my-cars/7?month=2030-01&period=3');

    // 3.Assert
    await waitFor(() => expect(editTitle()).toBeInTheDocument());
    expect(screen.getByLabelText('Número')).toHaveValue('1234');
  });

  it('testAPeriodTheCarDoesNotOfferIsIgnoredInTheUrl', async () => {
    // 1.Arrange / 2.Act
    renderManager('/my-cars/7?month=2030-08&period=99');

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Editar' })).toBeEnabled();
    expect(editTitle()).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('testBackAfterOpeningAPeriodClosesItsForm', async () => {
    // 1.Arrange
    const { router } = renderManager('/my-cars/7?month=2030-08');
    fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
    await waitFor(() => expect(editTitle()).toBeInTheDocument());

    // 2.Act
    await act(() => router.navigate(-1));

    // 3.Assert
    expect(editTitle()).not.toBeInTheDocument();
    expect(screen.getByLabelText('Número')).toHaveValue('');
    expect(monthHeader()).toBe('Agosto 2030');
  });

  it('testSavingAPeriodClosesItsFormAndBackLeavesThePage', async () => {
    // 1.Arrange
    vi.mocked(api.updateAvailability).mockResolvedValue(ok(PERIOD));
    const { router } = renderManager('/my-cars/7?month=2030-08');
    fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
    await waitFor(() => expect(editTitle()).toBeInTheDocument());
    fireEvent.click(screen.getByRole('button', { name: i18n.t('owner.availability.saveEdit') }));
    expect(await screen.findByRole('status')).toHaveTextContent(i18n.t('owner.availability.updatedNotice'));
    await waitFor(() => expect(editTitle()).not.toBeInTheDocument());

    // 2.Act
    await act(() => router.navigate(-1));

    // 3.Assert
    expect(router.state.location.pathname).toBe('/my-cars');
  });

  it('testCancellingAPeriodKeepsTheMonthChosenWhileEditing', async () => {
    // 1.Arrange
    renderManager('/my-cars/7?month=2030-08');
    fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
    await waitFor(() => expect(editTitle()).toBeInTheDocument());
    fireEvent.click(screen.getByRole('button', { name: i18n.t('owner.availability.nextMonth') }));
    await waitFor(() => expect(monthHeader()).toBe('Septiembre 2030'));

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('owner.availability.cancelEdit') }));

    // 3.Assert
    await waitFor(() => expect(editTitle()).not.toBeInTheDocument());
    expect(monthHeader()).toBe('Septiembre 2030');
  });

  it('testChangingTheMonthWithTheCalendarKeepsThePeriodBeingEdited', async () => {
    // 1.Arrange
    const { container, router } = renderManager('/my-cars/7?month=2030-08');
    const day = await findDay(container, 20);
    fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
    await waitFor(() => expect(editTitle()).toBeInTheDocument());

    // 2.Act
    fireEvent.keyDown(day, { key: 'ArrowRight', keyCode: 39, ctrlKey: true });

    // 3.Assert
    await waitFor(() => expect(monthHeader()).toBe('Septiembre 2030'));
    expect(router.state.location.search).toBe('?month=2030-09&period=3');
  });

  it('testAPeriodThatCannotBeReadClosesItsFormAndSaysSo', async () => {
    // 1.Arrange
    vi.mocked(api.fetchAvailability).mockRejectedValue(new Error('no answer'));

    // 2.Act
    const { router } = renderManager('/my-cars/7?month=2030-08&period=3');

    // 3.Assert
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?month=2030-08');
  });

  it('testAStretchThatEndedCannotBeWithdrawn', async () => {
    // 1.Arrange
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([{ ...STRETCH, from: '2020-08-03', to: '2020-08-04' }]);

    // 2.Act
    renderManager('/my-cars/7?month=2020-08');

    // 3.Assert
    expect(await screen.findByText(/100/, { selector: '.manage-period-card span' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Retirar' })).not.toBeInTheDocument();
  });

  it('testWithdrawAsksForConfirmationBeforeRemovingTheStretchDays', async () => {
    // 1.Arrange
    renderManager('/my-cars/7?month=2030-08');
    fireEvent.click(await screen.findByRole('button', { name: 'Retirar' }));
    const dialog = await screen.findByRole('dialog');

    // 2.Act
    fireEvent.click(within(dialog).getByRole('button', { name: 'Retirar' }));

    // 3.Assert — the stretch's days were withdrawn
    expect(await screen.findByRole('status')).toHaveTextContent('Los días fueron retirados.');
  });

  it('testWithdrawingDaysTellsThePageTheCarMayHaveChanged', async () => {
    // 1.Arrange
    let carOnThePage = 'before';
    renderManager('/my-cars/7?month=2030-08', () => { carOnThePage = 'reloaded'; });
    fireEvent.click(await screen.findByRole('button', { name: 'Retirar' }));
    const dialog = await screen.findByRole('dialog');

    // 2.Act
    fireEvent.click(within(dialog).getByRole('button', { name: 'Retirar' }));

    // 3.Assert
    await waitFor(() => expect(carOnThePage).toBe('reloaded'));
  });

  it('testSavingAPeriodTellsThePageTheCarMayHaveChanged', async () => {
    // 1.Arrange
    let carOnThePage = 'before';
    vi.mocked(api.updateAvailability).mockResolvedValue(ok(PERIOD));
    renderManager('/my-cars/7?month=2030-08&period=3', () => { carOnThePage = 'reloaded'; });

    // 2.Act
    fireEvent.click(await screen.findByRole('button', { name: i18n.t('owner.availability.saveEdit') }));

    // 3.Assert
    await waitFor(() => expect(carOnThePage).toBe('reloaded'));
  });

  it('testClosingTheConfirmationWithdrawsNothing', async () => {
    // 1.Arrange
    renderManager('/my-cars/7?month=2030-08');
    fireEvent.click(await screen.findByRole('button', { name: 'Retirar' }));
    const dialog = await screen.findByRole('dialog');

    // 2.Act
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancelar' }));

    // 3.Assert — the dialog closes and nothing is withdrawn
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Retirar' })).toBeInTheDocument();
  });

  it('testTheCalendarShowsTheNewPriceWhenOnlyThePriceOfAPeriodChanged', async () => {
    // 1.Arrange — after saving, the same days come back at another price
    vi.mocked(api.updateAvailability).mockResolvedValue(ok(PERIOD));
    const { container } = renderManager('/my-cars/7?month=2030-08&period=3');
    const save = await screen.findByRole('button', { name: i18n.t('owner.availability.saveEdit') });
    vi.mocked(api.fetchOfferedStretches).mockResolvedValue([{ ...STRETCH, dayPrice: 150 }]);

    // 2.Act
    fireEvent.click(save);

    // 3.Assert
    await waitFor(() => expect(container.querySelector('.owner-cal-readonly .fp-day-price')).toHaveTextContent('150'));
  });

  it.each([
    ['lack_doc', 'owner.availability.noNewPeriods.lack_doc'],
    ['admin_paused', 'owner.availability.noNewPeriods.admin_paused'],
  ] as const)('testACarThatTakesNoNewPeriodSaysWhyInsteadOfTheForm_%s', async (status, reason) => {
    // 1.Arrange / 2.Act
    renderManager('/my-cars/7?month=2030-08', undefined, { ...CAR, status });

    // 3.Assert — the periods it has can still be changed
    expect(await screen.findByRole('button', { name: 'Editar' })).toBeInTheDocument();
    expect(screen.getByText(i18n.t(reason))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: i18n.t('owner.availability.create') })).not.toBeInTheDocument();
  });

  it('testABlockedOwnerOnlyReadsThePeriods', async () => {
    // 1.Arrange / 2.Act
    renderManager('/my-cars/7?month=2030-08&period=3', undefined, CAR, true);

    // 3.Assert
    expect(await screen.findByText(/100/, { selector: '.manage-period-card span' })).toBeInTheDocument();
    expect(screen.getByText(i18n.t('owner.availability.noNewPeriods.blocked'))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Editar' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Retirar' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: i18n.t('owner.availability.saveEdit') })).not.toBeInTheDocument();
  });
});
