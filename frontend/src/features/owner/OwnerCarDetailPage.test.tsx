import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../api/types';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import OwnerCarDetailPage from './OwnerCarDetailPage';

vi.mock('./AvailabilityManager', () => ({ default: () => null }));
vi.mock('./GalleryManager', () => ({ default: () => null }));

const CAR = {
  plate: 'AA123BB',
  status: 'active',
  description: 'Un auto',
  minimumRentalDays: 1,
  brandName: 'Fiat',
  modelName: 'Cronos',
  modelValidated: true,
  links: { self: '/cars/33', owner: '/users/20', availabilities: '/cars/33/availabilities' },
};

async function saveAnswered(status: number, body: unknown) {
  vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
    init.method === 'PATCH'
      ? new Response(JSON.stringify(body), { status })
      : new Response(JSON.stringify(CAR), { status: 200 }));
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={['/my-cars/33?self=/cars/33']}>
        <Routes>
          <Route path="/my-cars/:id" element={<OwnerCarDetailPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
  fireEvent.change(screen.getByLabelText('Días mínimos de alquiler'), { target: { value: '400' } });
  fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));
  return screen.findByRole('alert');
}

describe('OwnerCarDetailPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    useSessionStore.setState({
      currentUserUri: '/users/20',
      currentUser: { role: 'user', links: { self: '/users/20' } } as unknown as UserDto,
    });
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    useSessionStore.setState({ currentUserUri: null, currentUser: null });
  });

  it.each([
    ['minimumRentalDays', 'Días mínimos de alquiler', 'Los días mínimos de alquiler deben estar entre 1 y 365'],
    ['description', 'Descripción', 'La descripción es demasiado larga'],
  ])('testARejectedFieldShowsTheReasonNextToIt_%s', async (field, label, message) => {
    // 1.Arrange / 2.Act
    const alert = await saveAnswered(400, { status: 400, errors: [{ field, message }] });

    // 3.Assert
    const input = screen.getByLabelText(label);
    expect(screen.getAllByRole('alert')).toEqual([alert]);
    expect(alert).toHaveTextContent(message);
    expect(input.parentElement).toContainElement(alert);
    expect(input).toHaveAttribute('aria-invalid', 'true');
    await waitFor(() => expect(input).toHaveFocus());
  });

  it.each([
    ['another field', 400, { status: 400, errors: [{ field: 'body', message: 'Inválido' }] }],
    ['a server error', 500, { status: 500 }],
  ])('testAFailureWithoutAFieldOfTheFormKeepsTheGeneralMessage_%s', async (_case, status, body) => {
    // 1.Arrange / 2.Act
    const alert = await saveAnswered(status, body);

    // 3.Assert
    expect(alert).toHaveTextContent('No se pudieron guardar los cambios.');
    expect(screen.getByLabelText('Días mínimos de alquiler')).not.toHaveAttribute('aria-invalid');
  });
});
