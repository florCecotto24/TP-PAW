import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation, useSearchParams } from 'react-router-dom';
import { afterEach, describe, expect, it } from 'vitest';

import { pageIndexFromParams } from '../../../api/pageParam';
import { useClampedPage } from './useClampedPage';

function Probe({ totalPages, ready }: { totalPages: number; ready: boolean }) {
  const [params] = useSearchParams();
  const location = useLocation();
  useClampedPage({ pageIndex: pageIndexFromParams(params), totalPages, ready });
  return <output aria-label="url">{location.search}</output>;
}

function renderAt(search: string, totalPages: number, ready: boolean) {
  render(
    <MemoryRouter initialEntries={[`/admin/users${search}`]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <Probe totalPages={totalPages} ready={ready} />
    </MemoryRouter>,
  );
}

describe('useClampedPage', () => {
  afterEach(() => {
    cleanup();
  });

  it('testClampsToLastPageWhenPastTheEnd', () => {
    // 1.Arrange
    const search = '?q=ana&page=99';

    // 2.Act
    renderAt(search, 3, true);

    // 3.Assert — 0-based: the third page is page=2, the filter stays
    expect(screen.getByLabelText('url')).toHaveTextContent('?q=ana&page=2');
  });

  it('testDoesNothingWhileLoading', () => {
    // 1.Arrange
    const search = '?page=99';

    // 2.Act
    renderAt(search, 1, false);

    // 3.Assert
    expect(screen.getByLabelText('url')).toHaveTextContent('?page=99');
  });

  it('testDoesNothingOnAValidPage', () => {
    // 1.Arrange
    const search = '?page=1';

    // 2.Act
    renderAt(search, 3, true);

    // 3.Assert
    expect(screen.getByLabelText('url')).toHaveTextContent('?page=1');
  });
});
