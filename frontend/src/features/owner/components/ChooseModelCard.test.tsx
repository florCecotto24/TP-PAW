import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../../../api/client';
import i18n from '../../../i18n';
import * as api from '../api';
import type { BrandDto, CarDto, ModelDto } from '../types';
import ChooseModelCard from './ChooseModelCard';

vi.mock('../api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../api')>()),
  createBrand: vi.fn(),
  createModel: vi.fn(),
  fetchBrands: vi.fn(),
  fetchModels: vi.fn(),
  patchCar: vi.fn(),
}));

const FIAT = { name: 'Fiat', validated: true, links: { self: '/brands/1' } } as BrandDto;
const CRONOS = { name: 'Cronos', validated: true, type: 'sedan', links: { self: '/brands/1/models/7' } } as ModelDto;
const CAR = { plate: 'AA123BB', status: 'lack_doc', links: { self: '/cars/33' } } as unknown as CarDto;

function ok<T>(data: T) {
  return { data, status: 200, page: {}, location: null, headers: new Headers() };
}

/** Answers the PATCH with the car linked to the model of the body. */
async function patched(_car: string, patch: { modelUri?: string }) {
  return ok({ ...CAR, links: { ...CAR.links, model: patch.modelUri } } as CarDto);
}

/** Like the car's page, which takes the card away once the car has a model. */
function OwnerScreen({ blocked }: { blocked: boolean }) {
  const [car, setCar] = useState(CAR);
  return car.links.model
    ? <p>Modelo {car.links.model}</p>
    : <ChooseModelCard car={car} blocked={blocked} onChosen={setCar} />;
}

async function renderCard(blocked = false) {
  await act(async () => { render(<OwnerScreen blocked={blocked} />); });
}

async function pick(selectId: string, option: string) {
  fireEvent.click(document.getElementById(selectId) as HTMLButtonElement);
  const button = await screen.findByRole('button', { name: option });
  await act(async () => { fireEvent.click(button); });
}

async function typeANewBrandAndModel() {
  await pick('detailBrand', 'Otro…');
  fireEvent.change(screen.getByLabelText('Nombre de la nueva marca'), { target: { value: 'Tesla' } });
  await pick('detailModel', 'Otro…');
  fireEvent.change(screen.getByLabelText('Nombre del nuevo modelo'), { target: { value: 'Model 3' } });
}

function save() {
  fireEvent.click(screen.getByRole('button', { name: 'Guardar marca y modelo' }));
}

describe('ChooseModelCard', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.mocked(api.fetchBrands).mockResolvedValue(ok([FIAT]));
    vi.mocked(api.fetchModels).mockResolvedValue(ok([CRONOS]));
    vi.mocked(api.patchCar).mockImplementation(patched);
  });

  afterEach(() => {
    cleanup();
    vi.resetAllMocks();
  });

  it('testTheOwnerGivesTheCarAModelOfTheCatalog', async () => {
    // 1.Arrange
    await renderCard();
    await pick('detailBrand', 'Fiat');
    await pick('detailModel', 'Cronos');

    // 2.Act
    save();

    // 3.Assert
    expect(await screen.findByText('Modelo /brands/1/models/7')).toBeInTheDocument();
  });

  it('testSavingWithoutABrandSaysItIsMissingAndFocusesIt', async () => {
    // 1.Arrange
    await renderCard();

    // 2.Act
    save();

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent(i18n.t('owner.publish.errors.brandRequired'));
    expect(document.getElementById('detailBrand')).toHaveFocus();
  });

  it('testRetryingAfterAFailureReusesTheBrandAndTheModelItCreated', async () => {
    // 1.Arrange — the catalog takes each name once, and the first PATCH fails
    vi.mocked(api.createBrand)
      .mockResolvedValueOnce(ok({ name: 'Tesla', validated: false, links: { self: '/brands/9' } } as BrandDto))
      .mockRejectedValue(new ApiError(409));
    vi.mocked(api.createModel)
      .mockResolvedValueOnce(ok({ name: 'Model 3', validated: false, links: { self: '/brands/9/models/9' } } as ModelDto))
      .mockRejectedValue(new ApiError(409));
    vi.mocked(api.patchCar).mockReset().mockRejectedValueOnce(new ApiError(500)).mockImplementation(patched);
    await renderCard();
    await typeANewBrandAndModel();
    save();
    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudieron guardar la marca y el modelo.');

    // 2.Act
    save();

    // 3.Assert
    expect(await screen.findByText('Modelo /brands/9/models/9')).toBeInTheDocument();
  });

  it('testABlockedOwnerReadsWhyInsteadOfTheForm', async () => {
    // 1.Arrange / 2.Act
    await renderCard(true);

    // 3.Assert
    expect(screen.getByText(/cuando se desbloquee tu cuenta/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Guardar marca y modelo' })).not.toBeInTheDocument();
  });
});
