import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import AdminCatalogPage from './AdminCatalogPage';

/** The pending brands the fake server keeps. */
const pendingBrands = new Set<string>();

vi.mock('../../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/apiDiscovery')>()),
  collectionQueryPath: (name: string) => `/${name}`,
}));

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  rejectBrand: async (self: string) => {
    pendingBrands.delete(self);
    return { data: undefined, status: 204, page: {}, headers: new Headers() };
  },
}));

vi.mock('../usePendingModels', () => ({
  usePendingModels: () => ({
    items: [
      { name: 'Cronos', brandName: 'Fiat', type: 'sedan', validated: false, links: { self: '/brands/1/models/7' } },
    ],
    page: { total: 1 },
    loading: false,
    error: null,
    reload: () => undefined,
  }),
}));

vi.mock('../usePagedList', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../usePagedList')>()),
  usePagedList: () => ({
    items: [{ name: 'Lada', validated: false, links: { self: '/brands/9' } }],
    page: { total: 1 },
    loading: false,
    error: null,
    reload: () => undefined,
  }),
}));

function renderPage() {
  render(
    <MemoryRouter initialEntries={['/admin/catalog']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AdminCatalogPage />
    </MemoryRouter>,
  );
}

describe('AdminCatalogPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    pendingBrands.clear();
    pendingBrands.add('/brands/9');
  });

  afterEach(() => {
    cleanup();
  });

  it('testRejectBrandAsksForConfirmation', () => {
    // 1.Arrange
    renderPage();

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Rechazar marca' }));

    // 3.Assert
    expect(screen.getByRole('dialog', { name: 'Rechazar marca' })).toHaveTextContent('¿Rechazar la marca Lada?');
    expect([...pendingBrands]).toEqual(['/brands/9']);
  });

  it('testThePendingModelsShowTheirBrandAndHowManyBrandsHaveThem', () => {
    // 1.Arrange / 2.Act
    renderPage();

    // 3.Assert
    expect(screen.getByRole('row', { name: /Cronos/ })).toHaveTextContent('Fiat');
    expect(screen.getByText('Marcas con modelos pendientes: 1')).toBeInTheDocument();
  });

  it('testRejectAnnouncesSuccess', async () => {
    // 1.Arrange
    renderPage();
    fireEvent.click(screen.getByRole('button', { name: 'Rechazar marca' }));

    // 2.Act
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Rechazar' }));

    // 3.Assert
    expect(await screen.findByRole('status')).toHaveTextContent('Se rechazó Lada.');
    expect([...pendingBrands]).toEqual([]);
  });
});
