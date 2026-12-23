import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../../../api/client';
import RequireAuth from '../../../components/RequireAuth';
import i18n from '../../../i18n';
import { useSessionStore } from '../../../session/sessionStore';
import * as api from '../api';
import type { BrandDto, CarCreateDto, CarDto, ModelDto } from '../types';
import PublishCarForm from './PublishCarForm';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  fetchBrands: vi.fn(),
  fetchModels: vi.fn(),
  publishCar: vi.fn(),
}));

const FIAT = { name: 'Fiat', validated: true, links: { self: '/brands/1' } } as BrandDto;
const CRONOS = { name: 'Cronos', validated: true, type: 'suv', links: { self: '/brands/1/models/7' } } as ModelDto;
const PICTURE = new File(['x'], 'front.png', { type: 'image/png' });

function ok<T>(data: T) {
  return { data, status: 200, page: {}, location: null, headers: new Headers() };
}

function PublishScreen() {
  const [car, setCar] = useState<CarDto | null>(null);
  return car ? <p>Publicado {car.plate}</p> : <PublishCarForm onPublished={setCar} />;
}

async function renderForm() {
  const router = createMemoryRouter(
    [
      { path: '/my-cars', element: <p>Mis autos</p> },
      { path: '/publish-car', element: <RequireAuth><PublishScreen /></RequireAuth> },
      { path: '/', element: <p>Inicio</p> },
      { path: '/login', element: <p>Ingresar</p> },
    ],
    { initialEntries: ['/my-cars', '/publish-car'], initialIndex: 1 },
  );
  await act(async () => { render(<RouterProvider router={router} />); });
  return router;
}

function plateInput() {
  return document.getElementById('publishPlate') as HTMLInputElement;
}

function typePlate() {
  fireEvent.change(plateInput(), { target: { value: 'AB123CD' } });
}

function choosePicture() {
  fireEvent.change(document.getElementById('publishPictures') as HTMLInputElement, { target: { files: [PICTURE] } });
}

function chooseInsurance(file: File) {
  fireEvent.change(document.getElementById('publishInsurance') as HTMLInputElement, { target: { files: [file] } });
}

async function goBack(router: Awaited<ReturnType<typeof renderForm>>) {
  await act(async () => { await router.navigate(-1); });
}

function leaveDialog() {
  return screen.queryByRole('dialog', { name: '¿Salir sin publicar?' });
}

function reloadIsHeld() {
  return !window.dispatchEvent(new Event('beforeunload', { cancelable: true }));
}

async function pick(selectId: string, option: string) {
  fireEvent.click(document.getElementById(selectId) as HTMLButtonElement);
  const button = await screen.findByRole('button', { name: option });
  await act(async () => { fireEvent.click(button); });
}

async function typeANewModel(name: string) {
  await pick('publishModel', 'Otro…');
  fireEvent.change(screen.getByLabelText('Nombre del nuevo modelo'), { target: { value: name } });
}

/** Publishes what is on screen and answers the car that left in the request. */
async function sentCar() {
  let sent: CarCreateDto | undefined;
  vi.mocked(api.publishCar).mockImplementation(async (car) => {
    sent = car;
    return ok({ plate: car.plate, links: { self: '/cars/9' } } as CarDto);
  });
  submit();
  await screen.findByText('Publicado AB123CD');
  return sent;
}

async function fillAValidForm() {
  await pick('publishBrand', 'Otro…');
  fireEvent.change(screen.getByLabelText('Nombre de la nueva marca'), { target: { value: 'Tesla' } });
  await typeANewModel('Model 3');
  typePlate();
  choosePicture();
}

function submit() {
  fireEvent.click(screen.getByRole('button', { name: i18n.t('owner.publish.submit') }));
}

describe('PublishCarForm', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
    URL.createObjectURL = () => 'blob:picture';
    URL.revokeObjectURL = () => {};
  });

  beforeEach(() => {
    useSessionStore.setState({ status: 'authenticated' });
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([]));
    vi.mocked(api.fetchModels).mockResolvedValue(ok([]));
  });

  afterEach(() => {
    cleanup();
    vi.resetAllMocks();
    vi.unstubAllGlobals();
    useSessionStore.setState({ status: 'anonymous' });
  });

  it('testSubmittingAnEmptyFormShowsThePhotoErrorWithTheFieldErrors', async () => {
    // 1.Arrange
    await renderForm();

    // 2.Act
    submit();

    // 3.Assert
    expect(await screen.findByText(i18n.t('owner.publish.errors.plateRequired'))).toBeTruthy();
    expect(screen.getByText(i18n.t('owner.publish.errors.picturesRequired'))).toBeTruthy();
  });

  it('testEveryServerFieldErrorShowsNextToItsField', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockImplementation(async (_car: CarCreateDto, pictures: File[]) => {
      if (pictures.length !== 1 || pictures[0] !== PICTURE) throw new Error('unexpected pictures');
      throw new ApiError(400, {
        status: 400,
        message: 'Validation failed.',
        errors: [
          { field: 'plate', message: 'Patente rechazada' },
          { field: 'minimumRentalDays', message: 'Mínimo rechazado' },
          { field: 'description', message: 'Descripción rechazada' },
        ],
      });
    });
    await renderForm();
    await fillAValidForm();

    // 2.Act
    submit();

    // 3.Assert
    expect(await screen.findByText('Patente rechazada')).toBeTruthy();
    expect(screen.getByText('Mínimo rechazado')).toBeTruthy();
    expect(screen.getByText('Descripción rechazada')).toBeTruthy();
    expect(document.getElementById('publishPlate')).toHaveFocus();
  });

  it('testABrandWithMoreModelsThanAPageOffersThemAll', async () => {
    // 1.Arrange
    const fiat = {
      name: 'Fiat',
      validated: true,
      links: { self: '/brands/1', models: 'http://localhost/api/brands/1/models' },
    } as unknown as BrandDto;
    const lastPage = 'http://localhost/api/brands/1/models?page=2&pageSize=8';
    const pageOf = (from: number, to: number) =>
      Array.from({ length: to - from + 1 }, (_, i) => ({
        name: `Modelo ${from + i}`,
        validated: true,
        links: { self: `/brands/1/models/${from + i}` },
      }));
    vi.stubGlobal('fetch', async (url: string) =>
      url === lastPage
        ? new Response(JSON.stringify(pageOf(9, 10)))
        : new Response(JSON.stringify(pageOf(1, 8)), { headers: { Link: `<${lastPage}>; rel="next"` } }));
    const actual = await vi.importActual<typeof import('../api')>('../api');
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([fiat]));
    vi.mocked(api.fetchModels).mockImplementation(actual.fetchModels);
    await renderForm();
    fireEvent.click(document.getElementById('publishBrand') as HTMLButtonElement);

    // 2.Act
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: 'Fiat' })); });
    fireEvent.click(document.getElementById('publishModel') as HTMLButtonElement);

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Modelo 10' })).toBeTruthy();
    expect(screen.getAllByRole('button', { name: /^Modelo \d+$/ })).toHaveLength(10);
  });

  it('testServerErrorsFocusTheFirstFieldOnScreenWhateverTheirOrder', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockRejectedValue(
      new ApiError(400, {
        status: 400,
        message: 'Validation failed.',
        errors: [
          { field: 'description', message: 'Descripción rechazada' },
          { field: 'minimumRentalDays', message: 'Mínimo rechazado' },
          { field: 'year', message: 'Año rechazado' },
        ],
      }),
    );
    await renderForm();
    await fillAValidForm();

    // 2.Act
    submit();

    // 3.Assert
    await screen.findByText('Descripción rechazada');
    expect(document.getElementById('publishYear')).toHaveFocus();
  });

  it('testThePhotoFieldNamesTheChosenFiles', async () => {
    // 1.Arrange
    await renderForm();
    const back = new File(['y'], 'back.png', { type: 'image/png' });

    // 2.Act
    fireEvent.change(document.getElementById('publishPictures') as HTMLInputElement, { target: { files: [PICTURE, back] } });

    // 3.Assert
    expect(screen.getByText('front.png, back.png')).toBeInTheDocument();
  });

  it('testAServerFieldErrorWithoutAFieldOfItsOwnShowsInTheAlert', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockRejectedValue(
      new ApiError(400, {
        status: 400,
        message: 'Validation failed.',
        errors: [{ field: 'type', message: 'Tipo rechazado' }],
      }),
    );
    await renderForm();
    await fillAValidForm();

    // 2.Act
    submit();

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent(i18n.t('owner.publish.errors.failed'));
  });

  it('testANewBrandAndModelTravelByNameWithTheirType', async () => {
    // 1.Arrange
    await renderForm();
    await fillAValidForm();
    fireEvent.change(screen.getByLabelText('Categoría'), { target: { value: 'coupe' } });

    // 2.Act
    const car = await sentCar();

    // 3.Assert
    expect(car).toEqual({
      plate: 'AB123CD',
      transmission: 'manual',
      powertrain: 'gasoline',
      minimumRentalDays: 1,
      brandName: 'Tesla',
      modelName: 'Model 3',
      type: 'coupe',
    });
  });

  it('testANewModelOfABrandOfTheCatalogTravelsWithTheNameOfTheBrand', async () => {
    // 1.Arrange
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([FIAT]));
    vi.mocked(api.fetchModels).mockResolvedValue(ok([CRONOS]));
    await renderForm();
    await pick('publishBrand', 'Fiat');
    await typeANewModel('Pulse');
    typePlate();
    choosePicture();

    // 2.Act
    const car = await sentCar();

    // 3.Assert
    expect(car).toMatchObject({ brandName: 'Fiat', modelName: 'Pulse', type: 'sedan' });
    expect(car).not.toHaveProperty('modelUri');
  });

  it('testANewBrandWhoseNameIsInTheListIsNotPublished', async () => {
    // 1.Arrange
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([FIAT]));
    vi.mocked(api.publishCar).mockResolvedValue(ok({ plate: 'AB123CD', links: { self: '/cars/9' } } as CarDto));
    await renderForm();
    await fillAValidForm();
    fireEvent.change(screen.getByLabelText('Nombre de la nueva marca'), { target: { value: ' fiat ' } });

    // 2.Act
    await act(async () => { submit(); });

    // 3.Assert
    expect(screen.getByText('Esa marca ya existe: elegila de la lista.')).toBeTruthy();
    expect(screen.queryByText('Publicado AB123CD')).toBeNull();
    expect(document.activeElement?.id).toBe('publishNewBrand');
  });

  it('testANewModelWhoseNameIsInTheListOfTheBrandIsNotPublished', async () => {
    // 1.Arrange
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([FIAT]));
    vi.mocked(api.fetchModels).mockResolvedValue(ok([CRONOS]));
    vi.mocked(api.publishCar).mockResolvedValue(ok({ plate: 'AB123CD', links: { self: '/cars/9' } } as CarDto));
    await renderForm();
    await pick('publishBrand', 'Fiat');
    await typeANewModel(' CRONOS ');
    typePlate();
    choosePicture();

    // 2.Act
    await act(async () => { submit(); });

    // 3.Assert
    expect(screen.getByText('Ese modelo ya existe para la marca: elegilo de la lista.')).toBeTruthy();
    expect(screen.queryByText('Publicado AB123CD')).toBeNull();
    expect(document.activeElement?.id).toBe('publishNewModel');
  });

  it('testAModelOfTheCatalogTravelsOnlyByItsUrn', async () => {
    // 1.Arrange
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([FIAT]));
    vi.mocked(api.fetchModels).mockResolvedValue(ok([CRONOS]));
    await renderForm();
    await pick('publishBrand', 'Fiat');
    await pick('publishModel', 'Cronos');
    typePlate();
    choosePicture();

    // 2.Act
    const car = await sentCar();

    // 3.Assert
    expect(car).toEqual({
      plate: 'AB123CD',
      transmission: 'manual',
      powertrain: 'gasoline',
      minimumRentalDays: 1,
      modelUri: '/brands/1/models/7',
    });
  });

  it('testARejectedNameOfABrandShowsNextToItsField', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockRejectedValue(
      new ApiError(400, {
        status: 400,
        message: 'Validation failed.',
        errors: [{ field: 'modelName', message: 'Modelo rechazado' }, { field: 'brandName', message: 'Marca rechazada' }],
      }),
    );
    await renderForm();
    await fillAValidForm();

    // 2.Act
    submit();

    // 3.Assert
    expect(await screen.findByText('Modelo rechazado')).toBeInTheDocument();
    expect(screen.getByLabelText('Nombre de la nueva marca')).toHaveAccessibleDescription('Marca rechazada');
    expect(screen.getByLabelText('Nombre de la nueva marca')).toHaveFocus();
  });

  it('testAnInsuranceTheServerWouldRejectIsNotSent', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockResolvedValue(ok({ plate: 'AB123CD', links: { self: '/cars/9' } } as CarDto));
    await renderForm();
    await fillAValidForm();
    chooseInsurance(new File(['p'], 'policy.txt', { type: 'text/plain' }));

    // 2.Act
    await act(async () => { submit(); });

    // 3.Assert
    const input = document.getElementById('publishInsurance');
    expect(screen.queryByText('Publicado AB123CD')).toBeNull();
    expect(input).toHaveAccessibleDescription(i18n.t('owner.publish.errors.insuranceInvalid'));
    expect(input).toHaveFocus();
  });

  it('testTakingTheRejectedInsuranceOutLetsTheCarBePublished', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockImplementation(async (_car, _pictures, insurance) => {
      if (insurance) throw new Error('unexpected insurance');
      return ok({ plate: 'AB123CD', links: { self: '/cars/9' } } as CarDto);
    });
    await renderForm();
    await fillAValidForm();
    chooseInsurance(new File(['p'], 'policy.txt', { type: 'text/plain' }));
    fireEvent.click(screen.getByRole('button', { name: 'Quitar seguro' }));

    // 2.Act
    submit();

    // 3.Assert
    expect(await screen.findByText('Publicado AB123CD')).toBeInTheDocument();
  });

  it('testAnInsuranceTheServerRejectsSaysSoInItsField', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockRejectedValue(
      new ApiError(400, { status: 400, code: 'car.insurance.invalid', message: 'Invalid insurance.' }),
    );
    await renderForm();
    await fillAValidForm();
    chooseInsurance(new File(['not a pdf'], 'policy.pdf', { type: 'application/pdf' }));

    // 2.Act
    submit();

    // 3.Assert
    const alert = await screen.findByRole('alert');
    const input = document.getElementById('publishInsurance');
    expect(input).toHaveAccessibleDescription(alert.textContent as string);
    expect(input).toHaveFocus();
  });

  it('testBackWithSomethingEnteredAsksAndStaysOnThePage', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(leaveDialog()).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/publish-car');
  });

  it('testALinkWithSomethingEnteredAsksBeforeLeaving', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();

    // 2.Act
    await act(async () => { await router.navigate('/'); });

    // 3.Assert
    expect(leaveDialog()).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/publish-car');
  });

  it('testTheLeaveDialogOpensWithTheFocusOnStaying', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Seguir publicando' })).toHaveFocus();
  });

  it('testStayingKeepsWhatWasEntered', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();
    choosePicture();
    await goBack(router);

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Seguir publicando' }));

    // 3.Assert
    expect(leaveDialog()).toBeNull();
    expect(router.state.location.pathname).toBe('/publish-car');
    expect(plateInput()).toHaveValue('AB123CD');
    expect(screen.getByText('front.png')).toBeInTheDocument();
  });

  it('testEscapeInTheLeaveDialogStays', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();
    await goBack(router);

    // 2.Act
    fireEvent.keyDown(document, { key: 'Escape' });

    // 3.Assert
    expect(leaveDialog()).toBeNull();
    expect(router.state.location.pathname).toBe('/publish-car');
  });

  it('testLeavingGoesWhereThePersonWasGoing', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();
    await goBack(router);

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Salir sin publicar' }));

    // 3.Assert
    expect(await screen.findByText('Mis autos')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/my-cars');
  });

  it('testBackWithNothingEnteredLeavesRightAway', async () => {
    // 1.Arrange
    const router = await renderForm();

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(router.state.location.pathname).toBe('/my-cars');
  });

  it('testBackWithOnlyAPhotoAsks', async () => {
    // 1.Arrange
    const router = await renderForm();
    choosePicture();

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(leaveDialog()).toBeInTheDocument();
  });

  it('testBackWithOnlyTheInsuranceAsks', async () => {
    // 1.Arrange
    const router = await renderForm();
    fireEvent.change(document.getElementById('publishInsurance') as HTMLInputElement, {
      target: { files: [new File(['p'], 'policy.pdf', { type: 'application/pdf' })] },
    });

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(leaveDialog()).toBeInTheDocument();
  });

  it('testAChangeOfQueryOnTheSamePageDoesNotAsk', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();

    // 2.Act
    await act(async () => { await router.navigate('/publish-car?step=2'); });

    // 3.Assert
    expect(leaveDialog()).toBeNull();
    expect(router.state.location.search).toBe('?step=2');
  });

  it('testLeavingAfterPublishingDoesNotAsk', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockResolvedValue(ok({ plate: 'AB123CD', links: { self: '/cars/9' } } as CarDto));
    const router = await renderForm();
    await fillAValidForm();
    submit();
    await screen.findByText('Publicado AB123CD');

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(router.state.location.pathname).toBe('/my-cars');
  });

  it('testBackWhilePublishingSaysTheCarMayBePublishedAnyway', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockReturnValue(new Promise(() => {}));
    const router = await renderForm();
    await fillAValidForm();
    submit();
    await screen.findByText(i18n.t('owner.publish.submitting'));

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(screen.getByRole('dialog', { name: '¿Salir mientras se publica?' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/publish-car');
  });

  it('testBackAfterAFailedSubmitStillAsks', async () => {
    // 1.Arrange
    vi.mocked(api.publishCar).mockRejectedValue(new ApiError(500));
    const router = await renderForm();
    await fillAValidForm();
    submit();
    await screen.findByRole('alert');

    // 2.Act
    await goBack(router);

    // 3.Assert
    expect(leaveDialog()).toBeInTheDocument();
  });

  it('testSigningOutHalfwayIsNotHeld', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();

    // 2.Act
    await act(async () => {
      useSessionStore.getState().logout();
      await router.navigate('/');
    });

    // 3.Assert
    expect(router.state.location.pathname).toBe('/');
  });

  it('testASessionThatExpiresHalfwayGoesToTheLogin', async () => {
    // 1.Arrange
    const router = await renderForm();
    typePlate();

    // 2.Act
    await act(async () => { useSessionStore.setState({ status: 'anonymous' }); });

    // 3.Assert
    expect(router.state.location.pathname).toBe('/login');
  });

  it('testReloadingWithSomethingEnteredIsHeldByTheBrowser', async () => {
    // 1.Arrange
    await renderForm();
    typePlate();

    // 2.Act
    const held = reloadIsHeld();

    // 3.Assert
    expect(held).toBe(true);
  });

  it('testReloadingAfterClearingTheFormIsNotHeld', async () => {
    // 1.Arrange
    await renderForm();
    typePlate();
    fireEvent.change(plateInput(), { target: { value: '' } });

    // 2.Act
    const held = reloadIsHeld();

    // 3.Assert
    expect(held).toBe(false);
  });
});
