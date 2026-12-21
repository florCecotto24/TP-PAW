import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../../../api/client';
import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import CarDetailPage from './CarDetailPage';

vi.mock('../../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
  expandItemTemplate: (name: string, id: string) => `/${name}/${id}`,
}));

vi.mock('../../../session/sessionStore', async (importOriginal) => {
  const original = await importOriginal<typeof import('../../../session/sessionStore')>();
  return { ...original, sessionClient: { follow: vi.fn(), get: vi.fn() } };
});

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/cars/999999']} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <Routes>
          <Route path="/cars/:id" element={<CarDetailPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('CarDetailPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testA404ShowsTheUnavailableNoticeNotALoadError', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow).mockRejectedValue(new ApiError(404));
    renderPage();

    // 2.Act
    const title = await screen.findByRole('heading', { name: 'Esta publicación no está disponible' });

    // 3.Assert
    expect(title).toBeInTheDocument();
    expect(screen.queryByText('No se pudo cargar el auto.')).toBeNull();
    expect(screen.getByRole('link', { name: 'Volver a la búsqueda' })).toBeInTheDocument();
  });

  it('testAnyOtherErrorKeepsTheLoadError', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow).mockRejectedValue(new ApiError(500));
    renderPage();

    // 2.Act
    const alert = await screen.findByRole('alert');

    // 3.Assert
    expect(alert).toHaveTextContent('No se pudo cargar el auto.');
  });
});
