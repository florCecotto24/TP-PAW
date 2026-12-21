import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import { CLIENT_CONFIG_FALLBACK, useClientConfigStore } from '../../api/clientConfig';
import i18n from '../../i18n';
import { useSessionStore } from '../../session/sessionStore';
import { rememberReturnTo } from './returnTo';
import VerifyEmailPage from './VerifyEmailPage';

vi.mock('../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
}));

const realVerifyEmailAndSignIn = useSessionStore.getState().verifyEmailAndSignIn;

describe('VerifyEmailPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    cleanup();
    await i18n.changeLanguage('es');
    vi.unstubAllGlobals();
    useClientConfigStore.setState({ config: null, ready: false });
    useSessionStore.setState({ verifyEmailAndSignIn: realVerifyEmailAndSignIn });
    localStorage.clear();
  });

  it.each([
    ['es', 'vence a los 7 min.'],
    ['en', 'expires after 7 min.'],
  ])('testTheSuggestionToAskForACodeSaysTheConfiguredMinutesIn_%s', async (language, expected) => {
    // 1.Arrange
    useClientConfigStore.setState({
      config: { ...CLIENT_CONFIG_FALLBACK, user: { ...CLIENT_CONFIG_FALLBACK.user, otpCodeTtlMinutes: 7 } },
      ready: true,
    });
    await i18n.changeLanguage(language);

    // 2.Act
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'ada@example.com' } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    );

    // 3.Assert
    expect(screen.getByText(new RegExp(expected.replace('.', '\\.')))).toBeTruthy();
  });

  it.each([
    ['es', 'Reenviar código', 'Revisá tu email: si el código anterior ya venció, te enviamos uno nuevo. Vale 7 min.'],
    ['en', 'Resend code', 'Check your email: if the previous code has expired, we sent you a new one. It is valid for 7 min.'],
  ])('testResendingDoesNotPromiseANewCodeIn_%s', async (language, button, expected) => {
    // 1.Arrange
    useClientConfigStore.setState({
      config: { ...CLIENT_CONFIG_FALLBACK, user: { ...CLIENT_CONFIG_FALLBACK.user, otpCodeTtlMinutes: 7 } },
      ready: true,
    });
    vi.stubGlobal('fetch', async () => new Response(null, { status: 204 }));
    await i18n.changeLanguage(language);
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'ada@example.com', registered: true } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: button }));

    // 3.Assert
    expect(await screen.findByRole('status')).toHaveTextContent(expected);
  });

  it('testACodePastTheLimitReadsTheMinutesToWait', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () =>
      new Response(JSON.stringify({ status: 429, code: 'otp_rate_limited' }), {
        status: 429,
        headers: { 'Retry-After': '899' },
      }));
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'ada@example.com', registered: true } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Código de verificación'), { target: { value: '000000' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Verificar' }));

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent('Demasiados intentos. Probá de nuevo en 15 minutos.');
  });

  it('testTheEmailFromTheRouterStateIsAlreadyThereAndANewCodeIsSuggested', () => {
    // 1.Arrange / 2.Act
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'ada@example.com' } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    );

    // 3.Assert
    expect(screen.getByText(/^Pedí un código nuevo para ada@example\.com/)).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Verificar' })).toHaveProperty('disabled', false);
  });

  it.each([
    ['es', 'Código de verificación', 'Verificar', 'El código de verificación es inválido o expiró.'],
    ['en', 'Verification code', 'Verify', 'The verification code is invalid or expired.'],
  ])('testAUsedCodeIsNamedIn_%s', async (language, label, button, expected) => {
    // 1.Arrange
    await i18n.changeLanguage(language);
    vi.stubGlobal('fetch', async () =>
      new Response(JSON.stringify({ status: 401, code: 'invalid_credentials' }), { status: 401 }));
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'ada@example.com', registered: true } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText(label), { target: { value: '000000' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: button }));

    // 3.Assert
    expect((await screen.findByRole('alert')).textContent).toBe(expected);
  });

  it('testTheMinutesFollowAConfigurationThatArrivesLate', () => {
    // 1.Arrange
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state: { email: 'ada@example.com' } }]}>
        <VerifyEmailPage />
      </MemoryRouter>,
    );

    // 2.Act
    act(() => useClientConfigStore.setState({
      config: { ...CLIENT_CONFIG_FALLBACK, user: { ...CLIENT_CONFIG_FALLBACK.user, otpCodeTtlMinutes: 7 } },
      ready: true,
    }));

    // 3.Assert
    expect(screen.getByText(/vence a los 7 min\./)).toBeTruthy();
  });

  function verifyWithCode(from?: string) {
    useSessionStore.setState({ verifyEmailAndSignIn: async () => undefined });
    const state = { email: 'ada@example.com', registered: true, ...(from ? { from } : {}) };
    render(
      <MemoryRouter initialEntries={[{ pathname: '/verify-email', state }]}>
        <Routes>
          <Route path="/verify-email" element={<VerifyEmailPage />} />
          <Route path="/cars/:id" element={<p>car screen</p>} />
          <Route path="/" element={<p>home screen</p>} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Código de verificación'), { target: { value: '123456' } });
    fireEvent.click(screen.getByRole('button', { name: 'Verificar' }));
  }

  it('testVerifyGoesBackToRememberedPath', async () => {
    // 1.Arrange — signed up from the car, then opened the mail's link in a new tab (no router state)
    rememberReturnTo('/cars/3?from=2027-01-08');

    // 2.Act
    verifyWithCode();

    // 3.Assert
    expect(await screen.findByText('car screen')).toBeTruthy();
  });

  it('testVerifyGoesHomeWithoutReturnPath', async () => {
    // 1.Arrange
    localStorage.clear();

    // 2.Act
    verifyWithCode();

    // 3.Assert
    expect(await screen.findByText('home screen')).toBeTruthy();
  });
});
