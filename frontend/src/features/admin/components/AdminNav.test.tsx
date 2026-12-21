import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import AdminNav from './AdminNav';

const BAND_WIDTH = 356;
const PILL_WIDTH = 90;

/** jsdom has no layout: five pills of 90px in a row, inside a scrolling band of 356px. */
function stubLayout() {
  vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
    const band = this.closest('ul');
    if (band === null || band === this) return new DOMRect(0, 0, BAND_WIDTH, 50);
    const index = Array.from(band.querySelectorAll('a')).indexOf(this as HTMLAnchorElement);
    return new DOMRect(index * PILL_WIDTH - band.scrollLeft, 0, PILL_WIDTH, 40);
  });
}

function renderAt(entry: string) {
  render(
    <MemoryRouter initialEntries={[entry]}>
      <AdminNav />
    </MemoryRouter>,
  );
}

function isWhollyInView(name: string): boolean {
  const { left, right } = screen.getByRole('link', { name }).getBoundingClientRect();
  return left >= 0 && right <= BAND_WIDTH;
}

describe('AdminNav', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(stubLayout);

  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it('testActivePillIsInViewOnEntry', () => {
    // 1.Arrange — the last section starts past the band's right edge

    // 2.Act
    renderAt('/admin/reservations');

    // 3.Assert
    expect(isWhollyInView('Reservas')).toBe(true);
  });

  it('testFocusBringsACutOffPillIntoViewOnTheRight', () => {
    // 1.Arrange
    renderAt('/admin');

    // 2.Act
    screen.getByRole('link', { name: 'Reservas' }).focus();

    // 3.Assert
    expect(isWhollyInView('Reservas')).toBe(true);
  });

  it('testFocusBringsACutOffPillIntoViewOnTheLeft', () => {
    // 1.Arrange
    renderAt('/admin/reservations');

    // 2.Act
    screen.getByRole('link', { name: 'Panel' }).focus();

    // 3.Assert
    expect(isWhollyInView('Panel')).toBe(true);
  });
});
