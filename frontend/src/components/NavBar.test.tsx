import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, useNavigate } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../api/types';
import i18n from '../i18n';
import NavBar from './NavBar';
import { useSessionStore } from '../session/sessionStore';

function renderNavBar() {
  render(
    <MemoryRouter initialEntries={['/search']}>
      <NavBar />
    </MemoryRouter>,
  );
}

// jsdom has no matchMedia: the offcanvas asks for its breakpoint, here always a phone width.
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

describe('NavBar', () => {
  beforeEach(async () => {
    stubPhoneWidth();
    await i18n.changeLanguage('es');
    act(() => useSessionStore.setState({ status: 'anonymous', currentUser: null }));
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('testLoggedOutShowsLogin', () => {
    // 1.Arrange / 2.Act
    renderNavBar();

    // 3.Assert
    expect(screen.getByRole('link', { name: 'Ingresar' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Registrarse' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Menú de tu cuenta' })).toBeNull();
  });

  it.each([
    [false, 0],
    [true, 1],
  ])('testTheAvatarOnlyAsksForAPhotoThatExists(%s)', (hasProfilePicture, photos) => {
    // 1.Arrange — the link is there with and without a photo
    act(() => useSessionStore.setState({
      status: 'authenticated',
      currentUser: {
        forename: 'Ada',
        surname: 'Lovelace',
        deleted: false,
        hasProfilePicture,
        links: { self: '/api/users/42', profilePicture: '/api/users/42/profile-picture' },
      } as unknown as UserDto,
    }));

    // 2.Act
    renderNavBar();

    // 3.Assert
    expect(document.querySelectorAll('img[src*="profile-picture"]')).toHaveLength(photos);
  });

  it('testTogglerOpensMenu', async () => {
    // 1.Arrange
    renderNavBar();
    const toggler = screen.getByRole('button', { name: 'Abrir menú' });
    const menuId = toggler.getAttribute('aria-controls');

    // 2.Act
    fireEvent.click(toggler);

    // 3.Assert
    const menu = await screen.findByRole('dialog');
    expect(menuId).toBeTruthy();
    expect(menu).toHaveAttribute('id', menuId);
    expect(menu).toBeVisible();
    expect(within(menu).getByRole('link', { name: 'Explorar' })).toBeInTheDocument();
  });

  it('testMenuClosesOnNavigation', async () => {
    // 1.Arrange
    function GoToSearchResults() {
      const navigate = useNavigate();
      return (
        <button type="button" onClick={() => navigate('/search?page=2')}>
          go
        </button>
      );
    }
    render(
      <MemoryRouter initialEntries={['/search']}>
        <NavBar />
        <GoToSearchResults />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Abrir menú' }));
    await screen.findByRole('dialog');

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'go' }));

    // 3.Assert
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });
});
