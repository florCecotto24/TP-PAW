import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import type { CarDto } from '../types';
import PublishResult from './PublishResult';

const CAR: CarDto = {
  plate: 'AA123BB',
  powertrain: 'gasoline',
  transmission: 'manual',
  type: 'sedan',
  status: 'active',
  minimumRentalDays: 1,
  brandName: 'Fiat',
  modelName: 'Cronos',
  createdAt: '2026-06-01T10:00:00Z',
  links: { self: '/cars/33', availabilities: '/cars/33/availabilities', model: '/models/7' },
};

function renderResult() {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <PublishResult car={CAR} user={null} newCatalogEntry={false} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('PublishResult', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it.each([
    [false, 'owner.pending.title'],
    [true, 'owner.confirmation.title'],
  ])('testTheResultFollowsTheStatusOfTheModel_validated=%s', async (validated, titleKey) => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () =>
      new Response(JSON.stringify({ name: 'Cronos', validated }), { status: 200 }));

    // 2.Act
    renderResult();

    // 3.Assert
    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent(i18n.t(titleKey));
  });
});
