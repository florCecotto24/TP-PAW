import { act, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import LoginPage from './LoginPage';
import { useSessionStore } from '../../session/sessionStore';

function StateProbe() {
  return <p>{`state ${JSON.stringify(useLocation().state)}`}</p>;
}

function VerifyEmailProbe() {
  return <p>{`verify ${JSON.stringify(useLocation().state)}`}</p>;
}

function ForgotPasswordProbe() {
  return <p>{`forgot ${JSON.stringify(useLocation().state)}`}</p>;
}

describe('LoginPage', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    act(() => useSessionStore.setState({ status: 'anonymous' }));
  });

  it('testAnAuthenticatedSessionGoesBackToWhereItCameFrom', async () => {
    // 1.Arrange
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

  it('testAFailureOfAnotherScreenDoesNotReadAsARejectedLogin', async () => {
    // 1.Arrange — a wrong verification code, before following the link to sign in
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ status: 401, code: 'invalid_credentials' }), { status: 401 }));
    await expect(useSessionStore.getState().verifyEmailAndSignIn('ada@example.com', '000000')).rejects.toMatchObject({ status: 401 });

    // 2.Act
    render(<MemoryRouter initialEntries={['/login']}><LoginPage /></MemoryRouter>);

    // 3.Assert
    expect(screen.queryByRole('alert')).toBeNull();
  });

  async function signInAnswered(status: number, code: string, headers: Record<string, string>, state?: { from: string }) {
    await i18n.changeLanguage('es');
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ status, code }), { status, headers }));
    render(
      <MemoryRouter initialEntries={[{ pathname: '/login', state }]}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordProbe />} />
          <Route path="/verify-email" element={<VerifyEmailProbe />} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });
    fireEvent.change(screen.getByLabelText('Contraseña'), { target: { value: 'wrong-pass-12' } });
    fireEvent.click(screen.getByRole('button', { name: 'Ingresar' }));
    return (await screen.findByRole('alert')).textContent;
  }

  it('testALockedOutAccountReadsTheMinutesToWait', async () => {
    // 1.Arrange / 2.Act
    const message = await signInAnswered(429, 'login_rate_limited', { 'Retry-After': '600' });

    // 3.Assert
    expect(message).toBe('Demasiados intentos. Probá de nuevo en 10 minutos.');
  });

  it('testAWrongPasswordReadsTheLoginError', async () => {
    // 1.Arrange / 2.Act
    const message = await signInAnswered(401, 'invalid_credentials', {});

    // 3.Assert
    expect(message).toBe(
      'Email o contraseña incorrectos. ¿Todavía no verificaste tu email? Verificalo acá',
    );
  });

  it('testTheVerifyLinkOfARejectedLoginCarriesTheEmailInTheRouterState', async () => {
    // 1.Arrange
    await signInAnswered(401, 'invalid_credentials', {}, { from: '/profile' });

    // 2.Act
    fireEvent.click(screen.getByRole('link', { name: 'Verificalo acá' }));

    // 3.Assert
    expect(await screen.findByText('verify {"email":"ada@example.com","from":"/profile"}')).toBeTruthy();
  });

  it('testAnAccountWithoutAPasswordReadsWhereToResetIt', async () => {
    // 1.Arrange / 2.Act
    const message = await signInAnswered(401, 'password_reset_required', {});

    // 3.Assert
    expect(message).toBe('Esta cuenta todavía no tiene contraseña. Restablecé tu contraseña');
  });

  it('testTheResetLinkCarriesTheEmailInTheRouterState', async () => {
    // 1.Arrange
    await signInAnswered(401, 'password_reset_required', {});

    // 2.Act
    fireEvent.click(screen.getByRole('link', { name: 'Restablecé tu contraseña' }));

    // 3.Assert
    expect(await screen.findByText('forgot {"email":"ada@example.com"}')).toBeTruthy();
  });

  it('testRegisterLinkCarriesFrom', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');
    render(
      <MemoryRouter initialEntries={[{ pathname: '/login', state: { from: '/cars/3/reservation/new?fromDateTime=x' } }]}>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<StateProbe />} />
        </Routes>
      </MemoryRouter>,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('link', { name: 'Registrarse' }));

    // 3.Assert
    expect(await screen.findByText('state {"from":"/cars/3/reservation/new?fromDateTime=x"}')).toBeTruthy();
  });
});
