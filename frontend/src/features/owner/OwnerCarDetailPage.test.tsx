import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../api/types';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import OwnerCarDetailPage from './OwnerCarDetailPage';
import type { CarDto } from './types';

vi.mock('./AvailabilityManager', () => ({
  default: ({ onChanged }: { onChanged: () => void }) => (
    <button type="button" onClick={onChanged}>Guardar período</button>
  ),
}));
vi.mock('./components/ChooseModelCard', () => ({
  default: ({ car, onChosen }: { car: CarDto; onChosen: (updated: CarDto) => void }) => (
    <button
      type="button"
      onClick={() => onChosen({ ...car, brandName: 'Tesla', modelName: 'Model 3', links: { ...car.links, model: '/brands/1/models/9' } })}
    >
      Elegir modelo
    </button>
  ),
}));
vi.mock('../../components/ryden', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../components/ryden')>()),
  AuthenticatedCoverMedia: ({ src }: { src: string }) => <div data-testid="cover">{src}</div>,
}));
vi.mock('./GalleryManager', () => ({
  default: ({ onChanged }: { onChanged: () => void }) => (
    <button type="button" onClick={onChanged}>Cambiar fotos</button>
  ),
}));

const CAR = {
  plate: 'AA123BB',
  status: 'active',
  description: 'Un auto',
  minimumRentalDays: 1,
  brandName: 'Fiat',
  modelName: 'Cronos',
  links: { self: '/cars/33', owner: '/users/20', availabilities: '/cars/33/availabilities', model: '/brands/1/models/7' },
};

const CAR_WITH_PICTURES = { ...CAR, links: { ...CAR.links, pictures: '/cars/33/pictures' } };

const CAR_WITHOUT_MODEL = {
  ...CAR,
  brandName: null,
  modelName: null,
  type: null,
  links: { ...CAR.links, model: undefined },
};

const coverShown = () => screen.queryByTestId('cover')?.textContent ?? null;

function renderDetail(query = '', state?: unknown) {
  const router = createMemoryRouter(
    [
      { path: '/my-cars', element: null },
      { path: '/my-cars/:id', element: <OwnerCarDetailPage /> },
      { path: '/my-cars/reservations/:carId', element: null },
    ],
    {
      initialEntries: ['/my-cars', { pathname: '/my-cars/33', search: `?self=/cars/33${query}`, state }],
    },
  );
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  );
  return router;
}

/** The request of the car's model gets this answer. */
function stubCarWithModel(status: number, model: unknown) {
  vi.stubGlobal('fetch', async (url: string) =>
    url.includes('/brands/1/models/7')
      ? new Response(JSON.stringify(model), { status })
      : new Response(JSON.stringify(CAR), { status: 200 }));
}

async function saveAnswered(status: number, body: unknown) {
  vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
    init.method === 'PATCH'
      ? new Response(JSON.stringify(body), { status })
      : new Response(JSON.stringify(CAR), { status: 200 }));
  renderDetail();
  fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
  fireEvent.change(screen.getByLabelText('Días mínimos de alquiler'), { target: { value: '20' } });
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
    ['minimumRentalDays', 'Días mínimos de alquiler', 'Los días mínimos de alquiler deben estar entre 1 y 30'],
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

  it('testAMinimumLongerThanAPeriodShowsWhyItWasNotSaved', async () => {
    // 1.Arrange / 2.Act
    const alert = await saveAnswered(400, { status: 400, code: 'car.minRentalDays.exceedsPeriod' });

    // 3.Assert
    expect(alert).toHaveTextContent(
      'El mínimo de días supera la duración de uno o más períodos de disponibilidad.');
    expect(screen.getByRole('button', { name: 'Guardar' })).toBeInTheDocument();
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
    ['active', '', true],
    ['deactivated', '', false],
    ['deactivated', '&edit=attributes', false],
  ])('testOnlyACarInUseCanBeChanged_%s%s', async (status, query, offered) => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () =>
      new Response(JSON.stringify({ ...CAR, status, hasInsurance: true }), { status: 200 }));

    // 2.Act
    renderDetail(query);

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Ver documento' })).toBeInTheDocument();
    for (const name of ['Editar', 'Reemplazar seguro', 'Eliminar seguro', 'Guardar período']) {
      expect(screen.queryAllByRole('button', { name })).toHaveLength(offered ? 1 : 0);
    }
    expect(screen.queryByRole('button', { name: 'Guardar' })).not.toBeInTheDocument();
  });

  it.each([
    ['es', /patente/],
    ['en', /plate/],
  ])('testDeactivatingWarnsThatThePlateCannotBePublishedAgain_%s', (lang, plate) => {
    // 1.Arrange
    const translate = i18n.getFixedT(lang);

    // 2.Act
    const warning = translate('owner.detail.confirmDeactivate');

    // 3.Assert
    expect(warning).toMatch(plate);
  });

  it('testADeactivatedCarWithoutInsuranceDoesNotAskForIt', async () => {
    // 1.Arrange
    stubCarWithStatus('deactivated');

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByText(i18n.t('owner.detail.insurance.missing'))).toBeInTheDocument();
    expect(screen.queryByLabelText(i18n.t('owner.detail.insurance.upload'))).not.toBeInTheDocument();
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

  it.each([
    ['unavailable', true],
    ['active', false],
    ['paused', false],
  ])('testOnlyAnUnavailableCarExplainsHowItComesBack_%s', async (status, shown) => {
    // 1.Arrange
    stubCarWithStatus(status);

    // 2.Act
    renderDetail();

    // 3.Assert
    await screen.findByText(i18n.t(`owner.enums.status.${status}`));
    expect(screen.queryAllByText(i18n.t('owner.detail.unavailableHint'))).toHaveLength(shown ? 1 : 0);
  });

  it('testAPhotoThatCompletesTheCarShowsItsNewStatus', async () => {
    // 1.Arrange
    stubCarWithStatus('lack_doc');
    renderDetail();
    const change = await screen.findByRole('button', { name: 'Cambiar fotos' });
    stubCarWithStatus('active');

    // 2.Act
    fireEvent.click(change);

    // 3.Assert
    expect(await screen.findByText(i18n.t('owner.enums.status.active'))).toBeInTheDocument();
  });

  it.each([
    ['the first photo is removed', ['/cars/33/pictures/1', '/cars/33/pictures/2'], ['/cars/33/pictures/2']],
    ['the first photo is added', [], ['/cars/33/pictures/1']],
    ['the only photo is removed', ['/cars/33/pictures/1'], []],
  ])('testTheHeaderShowsTheCoverOfTheGalleryWhen_%s', async (_case, before, after) => {
    // 1.Arrange
    let gallery = before;
    vi.stubGlobal('fetch', async (url: string) => {
      if (!url.includes('/pictures')) return new Response(JSON.stringify(CAR_WITH_PICTURES), { status: 200 });
      return gallery.length === 0
        ? new Response(null, { status: 204 })
        : new Response(JSON.stringify(gallery.map((self) => ({ kind: 'image', links: { self } }))), { status: 200 });
    });
    renderDetail();
    const change = await screen.findByRole('button', { name: 'Cambiar fotos' });
    await waitFor(() => expect(coverShown()).toBe(before[0] ?? null));
    gallery = after;

    // 2.Act
    fireEvent.click(change);

    // 3.Assert
    await waitFor(() => expect(coverShown()).toBe(after[0] ?? null));
  });

  it('testOfferingDaysShowsTheNewStatusAndKeepsWhatIsBeingTyped', async () => {
    // 1.Arrange
    stubCarWithStatus('unavailable');
    renderDetail('&edit=attributes');
    fireEvent.change(await screen.findByLabelText('Descripción'), { target: { value: 'A medio escribir' } });
    stubCarWithStatus('active');

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Guardar período' }));

    // 3.Assert
    expect(await screen.findByText(i18n.t('owner.enums.status.active'))).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('owner.enums.status.unavailable'))).not.toBeInTheDocument();
    expect(screen.getByLabelText('Descripción')).toHaveValue('A medio escribir');
  });

  it.each([
    ['without a model', CAR_WITHOUT_MODEL, true],
    ['with a model', CAR, false],
    ['deactivated', { ...CAR_WITHOUT_MODEL, status: 'deactivated' }, false],
  ])('testOnlyACarInUseWithoutAModelLetsItsOwnerChooseOne_%s', async (_case, car, offered) => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify(car), { status: 200 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    await screen.findByText(i18n.t(`owner.enums.status.${car.status}`));
    expect(screen.queryAllByRole('button', { name: 'Elegir modelo' })).toHaveLength(offered ? 1 : 0);
  });

  it.each([
    ['in use', 'lack_doc', /rechazó la marca o el modelo.*Elegí otros/],
    ['deactivated', 'deactivated', /rechazó la marca o el modelo que tenía este auto\.$/],
  ])('testACarWithoutAModelSaysWhyItCannotOfferDays_%s', async (_case, status, reason) => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () =>
      new Response(JSON.stringify({ ...CAR_WITHOUT_MODEL, status }), { status: 200 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByText(reason)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Guardar período' })).not.toBeInTheDocument();
  });

  it('testTheNameOfTheCarIsTheMainHeading', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify(CAR), { status: 200 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByRole('heading', { level: 1, name: 'Fiat Cronos' })).toBeInTheDocument();
  });

  it('testACarWithoutAModelHasATitleAndNoBadgeOfItsType', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify(CAR_WITHOUT_MODEL), { status: 200 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'Auto sin marca ni modelo' })).toBeInTheDocument();
    expect(screen.queryByText(/owner\.enums\.type/)).not.toBeInTheDocument();
  });

  it('testTheChosenModelReplacesTheFormAndNamesTheCar', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify(CAR_WITHOUT_MODEL), { status: 200 }));
    renderDetail();
    const choose = await screen.findByRole('button', { name: 'Elegir modelo' });

    // 2.Act
    fireEvent.click(choose);

    // 3.Assert
    expect(await screen.findByRole('heading', { name: 'Tesla Model 3' })).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Marca y modelo guardados.');
    expect(screen.queryByRole('button', { name: 'Elegir modelo' })).not.toBeInTheDocument();
  });

  it('testAMissingCarShowsTheNotFoundView', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ status: 404 }), { status: 404 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByText(i18n.t('notFound.title'))).toBeInTheDocument();
  });

  it('testACarOfSomeoneElseShowsTheForbiddenView', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () =>
      new Response(JSON.stringify({ ...CAR, links: { ...CAR.links, owner: '/users/99' } }), { status: 200 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByText(i18n.t('forbidden.title'))).toBeInTheDocument();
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

  it('testReservationsThatFailToLoadAreNotShownAsNone', async () => {
    // 1.Arrange
    const car = { ...CAR, links: { ...CAR.links, reservations: '/reservations?car=/cars/33' } };
    vi.stubGlobal('fetch', async (url: string) =>
      url.includes('/reservations')
        ? new Response(JSON.stringify({ status: 500 }), { status: 500 })
        : new Response(JSON.stringify(car), { status: 200 }));

    // 2.Act
    renderDetail();

    // 3.Assert
    expect(await screen.findByText(i18n.t('res.list.error'))).toBeInTheDocument();
    expect(screen.queryByText(i18n.t('owner.detail.upcomingReservations.empty'))).not.toBeInTheDocument();
  });

  it('testGoingToTheReservationsOfTheCarCarriesItsLink', async () => {
    // 1.Arrange
    stubCarWithStatus('active');
    const router = renderDetail();

    // 2.Act
    fireEvent.click(await screen.findByRole('link', { name: 'Ver reservas' }));

    // 3.Assert
    await waitFor(() => expect(router.state.location.pathname).toBe('/my-cars/reservations/33'));
    expect(router.state.location.state).toEqual({ carSelf: '/cars/33' });
  });

  const minDaysInput = () => screen.queryByLabelText('Días mínimos de alquiler');

  it('testBackAfterOpeningTheFormOfTheCarClosesIt', async () => {
    // 1.Arrange
    stubCarWithStatus('active');
    const router = renderDetail();
    fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
    await waitFor(() => expect(minDaysInput()).toBeInTheDocument());

    // 2.Act
    await act(() => router.navigate(-1));

    // 3.Assert
    expect(router.state.location.pathname).toBe('/my-cars/33');
    expect(minDaysInput()).not.toBeInTheDocument();
  });

  it.each([
    ['opened in the page', false],
    ['open when the page was entered', true],
  ])('testBackAfterCancellingTheFormLeavesThePage_%s', async (_case, openInTheUrl) => {
    // 1.Arrange
    stubCarWithStatus('active');
    const router = renderDetail(openInTheUrl ? '&edit=attributes' : '');
    if (!openInTheUrl) fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Cancelar' }));
    await waitFor(() => expect(minDaysInput()).not.toBeInTheDocument());

    // 2.Act
    await act(() => router.navigate(-1));

    // 3.Assert
    expect(router.state.location.pathname).toBe('/my-cars');
  });

  it('testAnUnknownEditModeInTheUrlIsIgnored', async () => {
    // 1.Arrange
    stubCarWithStatus('active');

    // 2.Act
    renderDetail('&edit=bogus');

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Editar' })).toBeInTheDocument();
    expect(minDaysInput()).not.toBeInTheDocument();
  });

  it('testOpeningAndSavingTheFormKeepsTheNoticeOfTheNewCar', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
      new Response(JSON.stringify(init.method === 'PATCH' ? { ...CAR, minimumRentalDays: 4 } : CAR), { status: 200 }));
    renderDetail('', { published: true });
    fireEvent.click(await screen.findByRole('button', { name: 'Editar' }));
    fireEvent.change(await screen.findByLabelText('Días mínimos de alquiler'), { target: { value: '4' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Guardar' }));

    // 3.Assert
    expect(await screen.findByText('Cambios guardados.')).toBeInTheDocument();
    expect(screen.getByText('4')).toBeInTheDocument();
    expect(screen.getByText(i18n.t('owner.published.title'))).toBeInTheDocument();
  });
});
