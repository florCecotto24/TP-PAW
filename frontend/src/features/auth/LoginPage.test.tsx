import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import LoginPage from './LoginPage';
import { useSessionStore } from '../../session/sessionStore';

describe('LoginPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    act(() => useSessionStore.setState({ status: 'anonymous' }));
  });

  it('testAnAuthenticatedSessionGoesBackToWhereItCameFrom', async () => {
    // 1.Arrange — RequireAuth sent us here, then the session came back (re-login after a password change)
    useSessionStore.setState({ status: 'authenticated' });

    // 2.Act
    render(
      <MemoryRouter initialEntries={[{ pathname: '/login', state: { from: '/profile' } }]}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/profile" element={<p>profile screen</p>} />
        </Routes>
      </MemoryRouter>,
    );

    // 3.Assert
    expect(await screen.findByText('profile screen')).toBeTruthy();
  });

  async function signInAnswered(status: number, code: string, headers: Record<string, string>) {
    await i18n.changeLanguage('es');
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ status, code }), { status, headers }));
    render(
      <MemoryRouter initialEntries={['/login']}>
        <LoginPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });
    fireEvent.change(screen.getByLabelText('Contraseña'), { target: { value: 'wrong-pass-12' } });
    fireEvent.click(screen.getByRole('button', { name: 'Ingresar' }));
    return (await screen.findByRole('alert')).textContent;
  }

  it('testALockedOutAccountReadsTheMinutesToWait', async () => {
    // 1.Arrange / 2.Act
    const message = await signInAnswered(429, 'otp_rate_limited', { 'Retry-After': '600' });

    // 3.Assert
    expect(message).toBe('Demasiados intentos. Probá de nuevo en 10 minutos.');
  });

  it('testAWrongPasswordReadsTheLoginError', async () => {
    // 1.Arrange / 2.Act
    const message = await signInAnswered(401, 'invalid_credentials', {});

    // 3.Assert
    expect(message).toBe('Email o contraseña incorrectos.');
  });
});
