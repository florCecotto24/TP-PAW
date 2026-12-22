import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../../i18n';
import type { CarDto } from '../../types';
import DetailHeader, { shareMethod } from './DetailHeader';

const CAR = {
  brandName: 'Chevrolet',
  modelName: 'Corvette',
  year: 1957,
  type: 'convertible',
  transmission: 'manual',
  powertrain: 'gasoline',
  ratingAvg: 4.9,
  links: { self: '/cars/3', owner: '/users/99' },
} as unknown as CarDto;

function renderHeader() {
  return render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <DetailHeader
        car={CAR}
        vehicleLabel="Chevrolet Corvette (1957)"
        reviewCount={21}
        reviewsAnchor="listing-reviews"
        save={{ kind: 'hidden' }}
      />
    </MemoryRouter>,
  );
}

describe('DetailHeader', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
    Reflect.deleteProperty(navigator, 'share');
    Reflect.deleteProperty(navigator, 'clipboard');
  });

  it('testShareMethodIsWebShareWhenAvailable', () => {
    // 1.Arrange
    const nav = { share: async () => undefined, clipboard: { writeText: async () => undefined } } as unknown as Navigator;

    // 2.Act
    const method = shareMethod(nav);

    // 3.Assert
    expect(method).toBe('webShare');
  });

  it('testShareMethodIsClipboardWithoutWebShare', () => {
    // 1.Arrange
    const nav = { clipboard: { writeText: async () => undefined } } as unknown as Navigator;

    // 2.Act
    const method = shareMethod(nav);

    // 3.Assert
    expect(method).toBe('clipboard');
  });

  it('testShareCopiesLinkWhenNoWebShare', async () => {
    // 1.Arrange
    Object.defineProperty(navigator, 'clipboard', { value: { writeText: async () => undefined }, configurable: true });
    renderHeader();
    const status = screen.getByRole('status');

    // 2.Act
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Compartir' }));
    });

    // 3.Assert
    expect(status).toHaveTextContent('Enlace copiado');
  });

  it('testShareShowsFailureWhenClipboardRejects', async () => {
    // 1.Arrange
    const writeText = () => Promise.reject(new Error('denied'));
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
    renderHeader();
    const status = screen.getByRole('status');

    // 2.Act
    await act(async () => {
      fireEvent.click(screen.getByRole('button', { name: 'Compartir' }));
    });

    // 3.Assert
    expect(status).toHaveTextContent('No se pudo copiar el enlace');
  });
});
