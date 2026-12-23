import { act, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../i18n';
import Layout from './Layout';
import { paths } from '../routes/paths';
import { useSessionStore } from '../session/sessionStore';

// jsdom has no matchMedia: the menu of the header asks for its breakpoint.
function stubPhoneWidth() {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  }));
}

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={<Layout />}>
          <Route path="*" element={<p>page</p>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  );
}

describe('Layout', () => {
  beforeEach(async () => {
    stubPhoneWidth();
    await i18n.changeLanguage('es');
    act(() => useSessionStore.setState({ status: 'anonymous', currentUser: null }));
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it.each([paths.login, paths.register])('testLeavesOutTheHeaderAndTheFooterOn %s', (path) => {
    // 1.Arrange / 2.Act
    renderAt(path);

    // 3.Assert
    expect(screen.queryByRole('navigation')).toBeNull();
    expect(screen.queryByRole('contentinfo')).toBeNull();
    expect(screen.getByRole('button', { name: 'EN' })).toBeTruthy();
  });

  it('testShowsTheHeaderAndTheFooterOnTheOtherScreens', () => {
    // 1.Arrange / 2.Act
    renderAt(paths.search);

    // 3.Assert
    expect(screen.getAllByRole('navigation').length).toBeGreaterThan(0);
    expect(screen.getByRole('contentinfo')).toBeTruthy();
  });
});
