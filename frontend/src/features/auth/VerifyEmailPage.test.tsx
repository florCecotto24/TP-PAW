import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import { CLIENT_CONFIG_FALLBACK, useClientConfigStore } from '../../api/clientConfig';
import i18n from '../../i18n';
import VerifyEmailPage from './VerifyEmailPage';

vi.mock('../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
}));

describe('VerifyEmailPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    await i18n.changeLanguage('es');
    vi.unstubAllGlobals();
    useClientConfigStore.setState({ config: null, ready: false });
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
    expect(screen.getByText(new RegExp(expected.replace('.', '\.')))).toBeTruthy();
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
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
      init.method === 'PATCH'
        ? new Response(null, { status: 204 })
        : new Response(JSON.stringify([{ links: { self: '/users/21' } }]), { status: 200 }));
    await i18n.changeLanguage(language);
    render(
      <MemoryRouter initialEntries={['/verify-email?email=ada@example.com']}>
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
      <MemoryRouter initialEntries={['/verify-email?email=ada@example.com']}>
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
});
