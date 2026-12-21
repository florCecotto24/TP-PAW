import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../../../api/client';
import i18n from '../../../i18n';
import * as api from '../api';
import type { BrandDto, CarCreateDto, CarDto, ModelDto } from '../types';
import PublishCarForm from './PublishCarForm';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  createBrand: vi.fn(),
  createModel: vi.fn(),
  fetchBrands: vi.fn(),
  fetchModels: vi.fn(),
  publishCar: vi.fn(),
}));

const PICTURE = new File(['x'], 'front.png', { type: 'image/png' });

function ok<T>(data: T) {
  return { data, status: 200, page: {}, location: null, headers: new Headers() };
}

function renderForm(onPublished: (car: CarDto, newCatalogEntry: boolean) => void = () => {}) {
  return render(
    <MemoryRouter>
      <PublishCarForm onPublished={onPublished} />
    </MemoryRouter>,
  );
}

async function chooseOther(selectId: string) {
  const button = document.getElementById(selectId) as HTMLButtonElement;
  fireEvent.click(button);
  fireEvent.click(await screen.findByRole('button', { name: 'Otro…' }));
}

async function fillAValidForm() {
  await chooseOther('publishBrand');
  fireEvent.change(screen.getByLabelText('Nombre de la nueva marca'), { target: { value: 'Tesla' } });
  await chooseOther('publishModel');
  fireEvent.change(screen.getByLabelText('Nombre del nuevo modelo'), { target: { value: 'Model 3' } });
  fireEvent.change(document.getElementById('publishPlate') as HTMLInputElement, { target: { value: 'AB123CD' } });
  fireEvent.change(document.getElementById('publishPictures') as HTMLInputElement, { target: { files: [PICTURE] } });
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
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([]));
    vi.mocked(api.fetchModels).mockResolvedValue(ok([]));
    vi.mocked(api.createBrand).mockImplementation(async (name) => {
      if (name !== 'Tesla') throw new Error('unexpected brand');
      return ok({ name, links: { self: '/brands/9' } } as BrandDto);
    });
    vi.mocked(api.createModel).mockImplementation(async (brand, name) => {
      if (brand.links.self !== '/brands/9' || name !== 'Model 3') throw new Error('unexpected model');
      return ok({ name, links: { self: '/models/9' } } as ModelDto);
    });
  });

  afterEach(() => {
    cleanup();
    vi.resetAllMocks();
  });

  it('testSubmittingAnEmptyFormShowsThePhotoErrorWithTheFieldErrors', async () => {
    // 1.Arrange
    renderForm();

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
    renderForm();
    await fillAValidForm();

    // 2.Act
    submit();

    // 3.Assert
    expect(await screen.findByText('Patente rechazada')).toBeTruthy();
    expect(screen.getByText('Mínimo rechazado')).toBeTruthy();
    expect(screen.getByText('Descripción rechazada')).toBeTruthy();
    expect(document.getElementById('publishPlate')).toHaveFocus();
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
    renderForm();
    await fillAValidForm();

    // 2.Act
    submit();

    // 3.Assert
    await screen.findByText('Descripción rechazada');
    expect(document.getElementById('publishYear')).toHaveFocus();
  });

  it('testThePhotoFieldNamesTheChosenFiles', () => {
    // 1.Arrange
    renderForm();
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
    renderForm();
    await fillAValidForm();

    // 2.Act
    submit();

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent(i18n.t('owner.publish.errors.failed'));
  });
});
