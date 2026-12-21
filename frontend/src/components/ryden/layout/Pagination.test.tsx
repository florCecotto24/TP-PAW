import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import i18n from '../../../i18n';
import Pagination from './Pagination';

function renderPagination(currentPage: number) {
  render(
    <MemoryRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <Pagination currentPage={currentPage} totalPages={2} baseUrl="/search?q=fiat" />
    </MemoryRouter>,
  );
}

describe('Pagination', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testNextLinkKeepsQueryAndSetsPage', () => {
    // 1.Arrange / 2.Act
    renderPagination(0);

    // 3.Assert
    expect(screen.getByRole('link', { name: 'Página siguiente' })).toHaveAttribute('href', '/search?q=fiat&page=1');
  });

  it('testFirstPageDisablesBackButtons', () => {
    // 1.Arrange / 2.Act
    renderPagination(0);

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Primera página' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Página anterior' })).toBeDisabled();
  });

  it('testShowsPageOfTotal', () => {
    // 1.Arrange / 2.Act
    renderPagination(1);

    // 3.Assert
    expect(screen.getByText('Página 2 de 2')).toBeInTheDocument();
  });
});
