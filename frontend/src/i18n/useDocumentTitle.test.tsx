import { cleanup, renderHook } from '@testing-library/react';
import type { ReactNode } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '.';
import { useDocumentTitle } from './useDocumentTitle';

function at(path: string) {
  return ({ children }: { children: ReactNode }) => <MemoryRouter initialEntries={[path]}>{children}</MemoryRouter>;
}

describe('useDocumentTitle', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testNewReservationRouteGetsItsOwnTitle', () => {
    // 1.Arrange
    const wrapper = at('/cars/7/reservation/new');

    // 2.Act
    renderHook(() => useDocumentTitle(), { wrapper });

    // 3.Assert
    expect(document.title).toBe('Nueva reserva · Ryden');
  });

  it.each([
    ['/admin', 'Administración'],
    ['/admin/panel', 'Administración'],
    ['/admin/users', 'Administrar usuarios'],
    ['/admin/users/create', 'Crear usuario admin'],
    ['/admin/catalog', 'Administrar catálogo'],
    ['/admin/cars', 'Administrar autos'],
    ['/admin/reservations', 'Administrar reservas'],
    ['/admin/reservations/4/chat', 'Chat de la reserva'],
    ['/my-cars', 'Mis autos'],
    ['/my-cars/car/7', 'Detalle de mi auto'],
    ['/my-cars/reservations/7', 'Reservas de mis autos'],
    ['/my-reservations/4', 'Detalle de la reserva'],
    ['/my-reservations/4/confirmation', 'Confirmación de reserva'],
  ])('testEveryScreenHasItsOwnTitle %s', (path, title) => {
    // 1.Arrange
    const wrapper = at(path);

    // 2.Act
    renderHook(() => useDocumentTitle(), { wrapper });

    // 3.Assert
    expect(document.title).toBe(`${title} · Ryden`);
  });

  it('testCarDetailKeepsItsTitle', () => {
    // 1.Arrange
    const wrapper = at('/cars/7');

    // 2.Act
    renderHook(() => useDocumentTitle(), { wrapper });

    // 3.Assert
    expect(document.title).toBe('Detalle del auto · Ryden');
  });
});
