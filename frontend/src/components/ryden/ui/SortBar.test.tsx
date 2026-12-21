import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../i18n';
import SortBar from './SortBar';

describe('SortBar', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testSortBarRendersOnlyGivenOptions', () => {
    // 1.Arrange
    const options = ['date,desc', 'price,asc'] as const;

    // 2.Act
    render(
      <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
        <SortBar baseUrl="/my-cars" options={options} currentSort="date,desc" />
      </MemoryRouter>,
    );

    // 3.Assert
    expect(screen.getAllByRole('link').map((link) => link.textContent)).toEqual([
      i18n.t('search.sort.dateDesc'),
      i18n.t('search.sort.priceAsc'),
    ]);
  });
});
