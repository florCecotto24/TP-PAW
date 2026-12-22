import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import MyCarsPage from './MyCarsPage';

const paging = vi.hoisted(() => ({ total: 1, totalPages: 1, pageSize: 6 }));

vi.mock('./hooks', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./hooks')>()),
  useMyCarsPage: () => ({
    isLoading: false,
    isError: false,
    data: {
      items: [
        {
          brandName: 'Fiat',
          modelName: 'Cronos',
          status: 'active',
          minimumRentalDays: 1,
          modelValidated: true,
          links: { self: '/cars/9' },
        },
      ],
      ...paging,
    },
  }),
}));

/** Shows the current URL and offers the browser's Back. */
function Harness() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output aria-label="url">{location.search}</output>
      <button type="button" onClick={() => navigate(-1)}>back</button>
      <MyCarsPage />
    </>
  );
}

function renderAt(entry: string) {
  return render(
    <MemoryRouter initialEntries={[entry]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <Routes>
        <Route path="/my-cars" element={<Harness />} />
      </Routes>
    </MemoryRouter>,
  );
}

function currentUrl(): string {
  return screen.getByLabelText('url').textContent ?? '';
}

function queryField(): HTMLInputElement {
  return screen.getByPlaceholderText(i18n.t('myCars.filter.query.placeholder')) as HTMLInputElement;
}

describe('MyCarsPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    useSessionStore.setState({ currentUserUri: '/users/5' });
    Object.assign(paging, { total: 1, totalPages: 1, pageSize: 6 });
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ currentUserUri: null });
  });

  it('testTheRangeAndThePagesUseTheSizeOfTheServer', () => {
    // 1.Arrange
    Object.assign(paging, { total: 13, totalPages: 3, pageSize: 6 });

    // 2.Act
    renderAt('/my-cars?page=1');

    // 3.Assert
    expect(screen.getByText(i18n.t('myCars.resultsRange', { from: 7, to: 12, count: 13 }))).toBeTruthy();
    expect(screen.getByRole('link', { name: i18n.t('pagination.pageAria', { page: 3 }) })).toBeTruthy();
  });

  it('testTickingAStatusIsOneHistoryEntry', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('owner.enums.status.paused') }));
    const applied = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — applied without "Buscar", as its own history entry
    expect([applied, currentUrl()]).toEqual(['?q=fiat&listingStatus=paused&page=0', '?q=fiat']);
  });

  it('testTypedTextAppliesWithTheSearchButton', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });
    const beforeApply = currentUrl();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: i18n.t('myCars.filter.search') }));

    // 3.Assert
    expect([beforeApply, currentUrl()]).toEqual(['?q=fiat', '?q=ford&page=0']);
  });

  it('testEnterInTheQuerySubmitsTheForm', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });

    // 2.Act
    fireEvent.submit(queryField().form as HTMLFormElement);

    // 3.Assert
    expect(currentUrl()).toBe('?q=ford&page=0');
  });

  it('testBackShowsTheQueryOfTheUrlNotTheUnappliedText', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'ford' } });
    fireEvent.click(screen.getByRole('button', { name: i18n.t('myCars.filter.search') }));
    fireEvent.change(queryField(), { target: { value: 'unapplied' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert
    expect([currentUrl(), queryField().value]).toEqual(['?q=fiat', 'fiat']);
  });

  it('testAnotherFilterDropsTheUnappliedText', () => {
    // 1.Arrange
    renderAt('/my-cars?q=fiat');
    fireEvent.change(queryField(), { target: { value: 'unapplied' } });

    // 2.Act
    fireEvent.click(screen.getByRole('checkbox', { name: i18n.t('owner.enums.status.paused') }));

    // 3.Assert
    expect(queryField().value).toBe('fiat');
  });
});
