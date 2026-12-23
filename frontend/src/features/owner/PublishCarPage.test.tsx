import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../api/types';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import * as api from './api';
import PublishCarPage from './PublishCarPage';
import type { BrandDto, CarDto, ModelDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  fetchBrands: vi.fn(),
  fetchModels: vi.fn(),
  fetchUser: vi.fn(),
  patchCbu: vi.fn(),
  publishCar: vi.fn(),
}));

const CBU = '1'.repeat(22);
const OWNER = { cbu: CBU, identityUploaded: true, links: { self: '/users/20' } } as unknown as UserDto;
const OWNER_WITHOUT_CBU = { ...OWNER, cbu: null } as unknown as UserDto;

function ok<T>(data: T) {
  return { data, status: 200, page: {}, location: null, headers: new Headers() };
}

async function renderPage() {
  const router = createMemoryRouter(
    [
      { path: '/my-cars', element: <p>Mis autos</p> },
      { path: '/my-cars/car/:id', element: <p>Detalle</p> },
      { path: '/publish-car', element: <PublishCarPage /> },
    ],
    { initialEntries: ['/my-cars', '/publish-car'], initialIndex: 1 },
  );
  await act(async () => { render(<RouterProvider router={router} />); });
  return router;
}

async function pick(selectId: string, option: string) {
  fireEvent.click(document.getElementById(selectId) as HTMLButtonElement);
  const button = await screen.findByRole('button', { name: option });
  await act(async () => { fireEvent.click(button); });
}

async function publish() {
  await pick('publishBrand', 'Fiat');
  await pick('publishModel', 'Cronos');
  fireEvent.change(screen.getByLabelText('Patente'), { target: { value: 'AB123CD' } });
  fireEvent.change(document.getElementById('publishPictures') as HTMLInputElement, {
    target: { files: [new File(['x'], 'front.png', { type: 'image/png' })] },
  });
  fireEvent.click(screen.getByRole('button', { name: 'Publicar' }));
  await screen.findByText('Detalle');
}

describe('PublishCarPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
    URL.createObjectURL = () => 'blob:picture';
    URL.revokeObjectURL = () => {};
  });

  beforeEach(() => {
    vi.stubGlobal('scrollTo', () => {});
    useSessionStore.setState({ status: 'authenticated', currentUserUri: '/users/20', currentUser: OWNER });
    vi.mocked(api.fetchUser).mockResolvedValue(ok(OWNER));
    vi.mocked(api.fetchBrands).mockResolvedValue(
      ok([{ name: 'Fiat', validated: true, links: { self: '/brands/1' } } as BrandDto]),
    );
    vi.mocked(api.fetchModels).mockResolvedValue(
      ok([{ name: 'Cronos', validated: true, type: 'sedan', links: { self: '/brands/1/models/7' } } as ModelDto]),
    );
    vi.mocked(api.publishCar).mockResolvedValue(ok({ plate: 'AB123CD', links: { self: '/cars/9' } } as CarDto));
  });

  afterEach(() => {
    cleanup();
    vi.resetAllMocks();
    vi.unstubAllGlobals();
    useSessionStore.setState({ status: 'anonymous', currentUserUri: null, currentUser: null });
  });

  it('testTheFormStartsAtTheMainHeadingAndSkipsNoLevel', async () => {
    // 1.Arrange / 2.Act
    await renderPage();

    // 3.Assert
    const levels = screen.getAllByRole('heading').map((heading) => Number(heading.tagName.slice(1)));
    expect(levels[0]).toBe(1);
    expect(levels.every((level, i) => i === 0 || level <= levels[i - 1] + 1)).toBe(true);
  });

  it('testPublishingGoesToTheCarWithItsUrn', async () => {
    // 1.Arrange
    const router = await renderPage();

    // 2.Act
    await publish();

    // 3.Assert
    expect(router.state.location.pathname).toBe('/my-cars/car/9');
    expect(new URLSearchParams(router.state.location.search).get('self')).toBe('/cars/9');
    expect(router.state.location.state).toEqual({ carSelf: '/cars/9', published: true });
  });

  it('testBackFromThePublishedCarSkipsTheFormAlreadySent', async () => {
    // 1.Arrange
    const router = await renderPage();
    await publish();

    // 2.Act
    await act(async () => { await router.navigate(-1); });

    // 3.Assert
    expect(router.state.location.pathname).toBe('/my-cars');
  });

  it('testTheCbuGivenToPublishReachesTheSession', async () => {
    // 1.Arrange
    useSessionStore.setState({ currentUser: OWNER_WITHOUT_CBU });
    vi.mocked(api.fetchUser).mockResolvedValue(ok(OWNER_WITHOUT_CBU));
    vi.mocked(api.patchCbu).mockResolvedValue(ok(OWNER));
    await renderPage();
    const cbu = screen.getByRole('textbox');
    fireEvent.change(cbu, { target: { value: CBU } });

    // 2.Act
    await act(async () => { fireEvent.submit(cbu.closest('form') as HTMLFormElement); });

    // 3.Assert
    expect(useSessionStore.getState().currentUser?.cbu).toBe(CBU);
  });

  it('testPublishingRequiresAnUploadedIdentityDocumentEvenWhenValidatedIsTrue', async () => {
    // 1.Arrange
    const ownerWithoutFile = {
      ...OWNER,
      identityUploaded: false,
      identityValidated: true,
    } as unknown as UserDto;
    useSessionStore.setState({ currentUser: ownerWithoutFile });
    vi.mocked(api.fetchUser).mockResolvedValue(ok(ownerWithoutFile));

    // 2.Act
    await renderPage();

    // 3.Assert
    expect(screen.queryByLabelText('Patente')).not.toBeInTheDocument();
  });
});
