import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../api/types';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import OwnerCarDetailPage from './OwnerCarDetailPage';

vi.mock('./AvailabilityManager', () => ({ default: () => null }));
vi.mock('./GalleryManager', () => ({
  default: ({ onPhotoAdded }: { onPhotoAdded: () => void }) => (
    <button type="button" onClick={onPhotoAdded}>Subir foto</button>
  ),
}));

const CAR = {
  plate: 'AA123BB',
  status: 'active',
  description: 'Un auto',
  minimumRentalDays: 1,
  brandName: 'Fiat',
  modelName: 'Cronos',
  links: { self: '/cars/33', owner: '/users/20', availabilities: '/cars/33/availabilities' },
};

function renderDetail() {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter initialEntries={['/my-cars/33?self=/cars/33']}>
        <Routes>
          <Route path="/my-cars/:id" element={<OwnerCarDetailPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

/** The car links the model 7, whose request gets this answer. */
function stubCarWithModel(status: number, model: unknown) {
  const car = { ...CAR, links: { ...CAR.links, model: '/models/7' } };
  vi.stubGlobal('fetch', async (url: string) =>
    url.includes('/models/7')
      ? new Response(JSON.stringify(model), { status })
      : new Response(JSON.stringify(car), { status: 200 }));
}

async function saveAnswered(status: number, body: unknown) {
  vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
    init.method === 'PATCH'
      ? new Response(JSON.stringify(body), { status })
      : new Response(JSON.stringify(CAR), { status: 200 }));
  renderDetail();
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

  function stubCarWithStatus(status: string) {
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ ...CAR, status }), { status: 200 }));
  }

  it.each([
    ['active', 'Pausar'],
    ['lack_doc', 'Pausar'],
    ['unavailable', 'Pausar'],
    ['paused', 'Despausar'],
  ])('testTheOwnerCanPauseOrResumeACar_%s', async (status, action) => {
    // 1.Arrange
    stubCarWithStatus(status);

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByRole('button', { name: action })).toBeInTheDocument();
  });

  it.each(['admin_paused', 'deactivated'])('testTheOwnerCannotPauseOrResumeACar_%s', async (status) => {
    // 1.Arrange
    stubCarWithStatus(status);

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByText(i18n.t(`owner.enums.status.${status}`))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /pausar$/i })).not.toBeInTheDocument();
  });

  it.each([
    ['without photos', {}, true],
    ['with a photo', { cover: '/cars/33/pictures/1' }, false],
  ])('testACarThatLacksSomethingSaysIfItIsThePhoto_%s', async (_case, cover, shown) => {
    // 1.Arrange
    const car = { ...CAR, status: 'lack_doc', links: { ...CAR.links, ...cover } };
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify(car), { status: 200 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    await screen.findByText(i18n.t('owner.enums.status.lack_doc'));
    expect(screen.queryAllByText(i18n.t('owner.detail.missingPhotoHint'))).toHaveLength(shown ? 1 : 0);
  });

  it('testAPhotoThatCompletesTheCarShowsItsNewStatus', async () => {
    // 1.Arrange
    stubCarWithStatus('lack_doc');
    renderDetail();
    const upload = await screen.findByRole('button', { name: 'Subir foto' });
    stubCarWithStatus('active');

    // 2.Act
    fireEvent.click(upload);

    // 3.Assert
    expect(await screen.findByText(i18n.t('owner.enums.status.active'))).toBeInTheDocument();
  });

  it('testACarOfAPendingModelCannotBeEditedYet', async () => {
    // 1.Arrange
    stubCarWithModel(200, { name: 'Cronos', validated: false });

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByText(i18n.t('owner.detail.modelPendingHint'))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Editar' })).not.toBeInTheDocument();
  });

  it.each([
    ['validated', 200, { name: 'Cronos', validated: true }],
    ['not readable', 404, { status: 404 }],
  ])('testACarWhoseModelIsNotPendingCanBeEdited_%s', async (_case, status, model) => {
    // 1.Arrange
    stubCarWithModel(status, model);

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Editar' })).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('owner.detail.modelPendingHint'))).not.toBeInTheDocument();
  });
});
