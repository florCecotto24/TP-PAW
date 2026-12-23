import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../../api/types';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import type { CarDto } from '../types';
import AdminCarsPage from './AdminCarsPage';

function car(id: number, owner: string): CarDto {
  return {
    plate: `AA${id}00BB`,
    status: 'active',
    brandName: 'Fiat',
    modelName: `Cronos ${id}`,
    links: { self: `/cars/${id}`, owner },
  } as unknown as CarDto;
}

const CARS = [car(1, '/users/1'), car(2, '/users/2')];

let storedCars: CarDto[] = CARS;
let listError: Error | null = null;

vi.mock('../../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/apiDiscovery')>()),
  collectionQueryPath: (name: string) => `/${name}`,
}));

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  fetchAdminUserLinks: async () => ['/users/1'],
}));

vi.mock('../usePagedList', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../usePagedList')>()),
  usePagedList: () => ({
    items: storedCars, page: { total: 2 }, loading: false, error: listError, reload: () => undefined,
  }),
}));

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/admin/cars']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <AdminCarsPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('AdminCarsPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
    storedCars = CARS;
    listError = null;
    useSessionStore.setState({ status: 'anonymous', currentUser: null });
  });

  it('testAFailedListIsNotShownAsEmpty', () => {
    // 1.Arrange
    storedCars = [];
    listError = new Error('down');

    // 2.Act
    renderPage();

    // 3.Assert
    expect(screen.getByRole('alert')).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('admin.cars.empty'))).not.toBeInTheDocument();
  });

  it('testPauseIsOfferedOnlyForCarsOfNonAdminOwners', async () => {
    // 1.Arrange
    renderPage();

    // 2.Act — wait for the admin list to arrive
    const pauseButtons = await screen.findAllByRole('button', { name: /^Pausar/ });

    // 3.Assert — the car of the admin (/users/1) has none, the other one has
    expect(pauseButtons).toHaveLength(1);
    const rows = screen.getAllByRole('row');
    expect(rows[1]).not.toHaveTextContent(/Pausar/);
    expect(rows[2]).toHaveTextContent(/Pausar/);
  });

  it('testLiftingThePauseIsOfferedForEveryCarExceptTheOnesOfTheAdmin', () => {
    // 1.Arrange
    storedCars = CARS.map((c) => ({ ...c, status: 'admin_paused' }));
    useSessionStore.setState({
      status: 'authenticated',
      currentUser: { role: 'admin', links: { self: '/users/1' } } as unknown as UserDto,
    });

    // 2.Act
    renderPage();

    // 3.Assert
    const rows = screen.getAllByRole('row');
    expect(within(rows[1]).queryByRole('button')).toBeNull();
    expect(within(rows[2]).getByRole('button', { name: i18n.t('admin.cars.actions.unpause') })).toBeInTheDocument();
  });

  it('testPauseIsHiddenWhileTheAdminListLoads', () => {
    // 1.Arrange
    renderPage();

    // 2.Act — nothing awaited: the admin links are still pending

    // 3.Assert
    expect(screen.queryByRole('button', { name: /^Pausar/ })).toBeNull();
  });
});
