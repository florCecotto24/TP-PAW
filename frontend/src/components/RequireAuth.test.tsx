import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import type { UserDto } from '../api/types';
import i18n from '../i18n';
import { useSessionStore } from '../session/sessionStore';
import RequireAuth from './RequireAuth';

function LoginProbe() {
  const location = useLocation();
  const state = location.state as { from?: string } | null;
  return <div data-testid="login-from">{state?.from ?? ''}</div>;
}

function renderGuarded(initialPath: string, admin = false) {
  render(
    <MemoryRouter initialEntries={[initialPath]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <Routes>
        <Route path="/login" element={<LoginProbe />} />
        <Route
          path="/protected"
          element={(
            <RequireAuth admin={admin}>
              <div>Secret content</div>
            </RequireAuth>
          )}
        />
      </Routes>
    </MemoryRouter>,
  );
}

describe('RequireAuth', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ status: 'anonymous', currentUserUri: null, currentUser: null });
  });

  it('testRedirectsAnonymousUserToLoginPreservingDestination', () => {
    // 1.Arrange
    useSessionStore.setState({ status: 'anonymous', currentUserUri: null, currentUser: null });

    // 2.Act
    renderGuarded('/protected?tab=2');

    // 3.Assert
    expect(screen.getByTestId('login-from')).toHaveTextContent('/protected?tab=2');
  });

  it('testRendersChildrenForAuthenticatedUser', () => {
    // 1.Arrange
    useSessionStore.setState({
      status: 'authenticated',
      currentUser: { role: 'user', links: { self: '/users/5' } } as unknown as UserDto,
    });

    // 2.Act
    renderGuarded('/protected');

    // 3.Assert
    expect(screen.getByText('Secret content')).toBeInTheDocument();
  });

  it('testShowsLoadingWhileAdminProfileRehydrates', () => {
    // 1.Arrange
    useSessionStore.setState({ status: 'authenticated', currentUserUri: '/users/5', currentUser: null });

    // 2.Act
    renderGuarded('/protected', true);

    // 3.Assert
    expect(screen.queryByText('Secret content')).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'No tenés permiso para ver esta página' })).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toBeInTheDocument();
  });

  it('testRendersForbiddenPageForNonAdminOnAdminRoute', () => {
    // 1.Arrange
    useSessionStore.setState({
      status: 'authenticated',
      currentUser: { role: 'user', links: { self: '/users/5' } } as unknown as UserDto,
    });

    // 2.Act
    renderGuarded('/protected', true);

    // 3.Assert
    expect(screen.getByRole('heading', { name: 'No tenés permiso para ver esta página' })).toBeInTheDocument();
    expect(screen.queryByText('Secret content')).not.toBeInTheDocument();
  });

  it('testRendersChildrenForAdminOnAdminRoute', () => {
    // 1.Arrange
    useSessionStore.setState({
      status: 'authenticated',
      currentUser: { role: 'admin', links: { self: '/users/1' } } as unknown as UserDto,
    });

    // 2.Act
    renderGuarded('/protected', true);

    // 3.Assert
    expect(screen.getByText('Secret content')).toBeInTheDocument();
  });
});
