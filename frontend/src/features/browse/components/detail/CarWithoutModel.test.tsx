import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../../i18n';
import type { CarDto } from '../../types';
import DetailHeader from './DetailHeader';
import DetailSpecs from './DetailSpecs';

/** A car whose model was rejected: the API sends its brand, model and type as null. */
const CAR: CarDto = {
  brandName: null,
  modelName: null,
  type: null,
  transmission: 'manual',
  powertrain: 'gasoline',
  status: 'lack_doc',
  minimumRentalDays: 1,
  createdAt: '2026-01-01T00:00:00Z',
  links: { self: '/cars/3' },
};

describe('a car without a model', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testHeaderNamesItAndLeavesTheTypeOut', () => {
    // 1.Arrange / 2.Act
    render(
      <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <DetailHeader
          car={CAR}
          vehicleLabel="Auto sin marca ni modelo"
          reviewCount={0}
          reviewsAnchor="listing-reviews"
          save={{ kind: 'hidden' }}
        />
      </MemoryRouter>,
    );

    // 3.Assert
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Auto sin marca ni modelo');
    expect(document.body.textContent).not.toContain('browse.carType');
  });

  it('testSpecsLeaveTheTypeOut', () => {
    // 1.Arrange / 2.Act
    render(<DetailSpecs car={CAR} />);

    // 3.Assert
    expect(document.body.textContent).not.toContain('browse.carType');
  });
});
