import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { buildFlexMonthOptions } from '../flexibleSearch';
import ExploreSearchForm from './ExploreSearchForm';

vi.mock('../hooks', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../hooks')>();
  return { ...actual, useNeighborhoods: () => ({ data: [] }) };
});

function Location() {
  const location = useLocation();
  return <output aria-label="location">{`${location.pathname}${location.search}`}</output>;
}

function renderForm() {
  render(
    <MemoryRouter initialEntries={['/']}>
      <Routes>
        <Route path="/" element={<ExploreSearchForm formId="testSearchForm" showFilters={false} />} />
        <Route path="/search" element={<Location />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('ExploreSearchForm', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testTheVisibleDateFieldsHaveAName', () => {
    // 1.Arrange — flatpickr hides each date input and shows a copy of it

    // 2.Act
    renderForm();

    // 3.Assert
    expect(screen.getByRole('textbox', { name: i18n.t('searchBar.from.ariaLabel') })).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: i18n.t('searchBar.until.ariaLabel') })).toBeInTheDocument();
  });

  it('testFlexibleSearchKeepsTheMonthShownByDefault', () => {
    // 1.Arrange — the switch on, the month left as the button shows it
    renderForm();
    const shownMonth = buildFlexMonthOptions('es')[0].value;
    fireEvent.click(screen.getByRole('switch', { name: 'Tengo fechas flexibles' }));

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Buscar' }));

    // 3.Assert
    expect(screen.getByLabelText('location').textContent).toBe(
      `/search?flexible=true&flexMonth=${shownMonth}`,
    );
  });
});
