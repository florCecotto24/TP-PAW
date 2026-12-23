import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../i18n';
import type { CarDto } from '../types';
import PublishedNotice from './PublishedNotice';

const CAR: CarDto = {
  plate: 'AA123BB',
  powertrain: 'gasoline',
  transmission: 'manual',
  type: 'sedan',
  status: 'active',
  hasInsurance: true,
  minimumRentalDays: 1,
  brandName: 'Fiat',
  modelName: 'Cronos',
  createdAt: '2026-06-01T10:00:00Z',
  links: { self: '/cars/33', availabilities: '/cars/33/availabilities', model: '/brands/1/models/7' },
};
const WITHOUT_INSURANCE: CarDto = { ...CAR, status: 'lack_doc', hasInsurance: false };

const PENDING = /pendientes de aprobación/;
const LACK_DOC = /no cargaste el seguro/;
const READY = /Ya podés cargar su disponibilidad/;

function renderNotice(car: CarDto, modelPending: boolean, state: unknown = { carSelf: '/cars/33', published: true }) {
  render(
    <MemoryRouter initialEntries={[{ pathname: '/my-cars/car/33', state }]}>
      <PublishedNotice car={car} modelPending={modelPending} />
    </MemoryRouter>,
  );
}

describe('PublishedNotice', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(cleanup);

  it('testACarWithEverythingIsReadyForItsAvailability', () => {
    // 1.Arrange / 2.Act
    renderNotice(CAR, false);

    // 3.Assert
    expect(screen.getByText(READY)).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('¡Auto publicado!');
    expect(screen.getByRole('status')).toHaveTextContent('Publicaste tu Fiat Cronos.');
  });

  it('testACarWithoutInsuranceSaysWhatItLacks', () => {
    // 1.Arrange / 2.Act
    renderNotice(WITHOUT_INSURANCE, false);

    // 3.Assert
    expect(screen.getByText(LACK_DOC)).toBeInTheDocument();
    expect(screen.queryByText(READY)).toBeNull();
  });

  it('testANewModelSaysItWaitsForAnAdminAlongWithTheMissingInsurance', () => {
    // 1.Arrange / 2.Act
    renderNotice(WITHOUT_INSURANCE, true);

    // 3.Assert
    expect(screen.getByText(PENDING)).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Publicación en revisión');
    expect(screen.getByText(LACK_DOC)).toBeInTheDocument();
  });

  it('testArrivingFromAnotherPageShowsNoNotice', () => {
    // 1.Arrange / 2.Act
    renderNotice(CAR, false, { carSelf: '/cars/33' });

    // 3.Assert
    expect(screen.queryByRole('status')).toBeNull();
  });
});
