import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import { CLIENT_CONFIG_FALLBACK, useClientConfigStore } from '../../api/clientConfig';
import i18n from '../../i18n';
import ForgotResetPage from './ForgotResetPage';

vi.mock('../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
}));

describe('ForgotResetPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    cleanup();
    await i18n.changeLanguage('es');
    vi.unstubAllGlobals();
    useClientConfigStore.setState({ config: null, ready: false });
  });

  it('testTheConfirmationOfTheSentCodeSaysTheConfiguredMinutes', async () => {
    // 1.Arrange
    useClientConfigStore.setState({
      config: { ...CLIENT_CONFIG_FALLBACK, user: { ...CLIENT_CONFIG_FALLBACK.user, otpCodeTtlMinutes: 7 } },
      ready: true,
    });
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
      init.method === 'PATCH'
        ? new Response(null, { status: 204 })
        : new Response(JSON.stringify([{ links: { self: '/users/21' } }]), { status: 200 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Enviar código' }));

    // 3.Assert
    expect(await screen.findByText(/el código vale 7 min desde que salió\. Si ya habías pedido uno y sigue vigente, usá ése\./)).toBeTruthy();
  });

  it('testTheEmailFromTheLoginIsAlreadyFilledInToAskForTheCode', () => {
    // 1.Arrange / 2.Act
    render(
      <MemoryRouter initialEntries={[{ pathname: '/forgot-password', state: { email: 'ada@example.com' } }]}>
        <ForgotResetPage />
      </MemoryRouter>,
    );

    // 3.Assert
    expect(screen.getByLabelText('Email')).toHaveProperty('value', 'ada@example.com');
    expect(screen.getByRole('button', { name: 'Enviar código' })).toBeTruthy();
  });

  async function askForACode(retryAfter: Record<string, string>) {
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
      init.method === 'PATCH'
        ? new Response(JSON.stringify({ status: 429, code: 'user.otp.attemptsExceeded' }), {
            status: 429,
            headers: retryAfter,
          })
        : new Response(JSON.stringify([{ links: { self: '/users/21' } }]), { status: 200 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });
    fireEvent.click(screen.getByRole('button', { name: 'Enviar código' }));
    return (await screen.findByRole('alert')).textContent;
  }

  it('testARequestPastTheQuotaReadsTheMinutesToWait', async () => {
    // 1.Arrange / 2.Act
    const message = await askForACode({ 'Retry-After': '2400' });

    // 3.Assert
    expect(message).toBe('Demasiados intentos. Probá de nuevo en 40 minutos.');
  });

  it('testARequestPastTheQuotaWithoutTheHeaderReadsAFewMinutes', async () => {
    // 1.Arrange / 2.Act
    const message = await askForACode({});

    // 3.Assert
    expect(message).toBe('Demasiados intentos. Probá de nuevo en unos minutos.');
  });

  it('testAnUnverifiedAccountIsToldToVerifyItsEmailWithALinkToDoIt', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
      init.method === 'PATCH'
        ? new Response(JSON.stringify({ status: 409, code: 'user.email.notVerified' }), { status: 409 })
        : new Response(JSON.stringify([{ links: { self: '/users/21' } }]), { status: 200 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Enviar código' }));

    // 3.Assert
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Verificá tu email primero');
    expect(screen.getByRole('link', { name: 'Verificar mi email' })).toHaveProperty(
      'href',
      expect.stringMatching(/\/verify-email$/),
    );
  });

  async function resetWithARejectedCode(
    language: string,
    labels: Record<string, string>,
    code = 'invalid_credentials',
  ) {
    await i18n.changeLanguage(language);
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) =>
      init.method === 'PATCH'
        ? new Response(JSON.stringify({ status: 401, code }), { status: 401 })
        : new Response(JSON.stringify([{ links: { self: '/users/21' } }]), { status: 200 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password?email=ada@example.com']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText(labels.code), { target: { value: '000000' } });
    fireEvent.change(screen.getByLabelText(labels.password), { target: { value: 'una-clave-larga' } });
    fireEvent.change(screen.getByLabelText(labels.confirm), { target: { value: 'una-clave-larga' } });
    fireEvent.click(screen.getByRole('button', { name: labels.submit }));
    return screen.findByRole('alert');
  }

  const ES = {
    code: 'Código de recuperación',
    password: 'Nueva contraseña',
    confirm: 'Confirmar nueva contraseña',
    submit: 'Restablecer contraseña',
  };
  const EN = {
    code: 'Reset code',
    password: 'New password',
    confirm: 'Confirm new password',
    submit: 'Reset password',
  };

  it.each([
    ['es', ES, 'El código de recuperación es inválido o expiró. Pedir otro código'],
    ['en', EN, 'The reset code is invalid or expired. Ask for another code'],
  ])('testARejectedCodeIsNamedAndAnotherCanBeAskedForIn_%s', async (language, labels, expected) => {
    // 1.Arrange / 2.Act
    const alert = await resetWithARejectedCode(language, labels);

    // 3.Assert
    expect(alert.textContent).toBe(expected);
  });

  it.each([
    ['es', ES, 'El código de recuperación es inválido o expiró. Pedir otro código'],
    ['en', EN, 'The reset code is invalid or expired. Ask for another code'],
  ])('testARejectedCodeOfAnAccountWithoutAPasswordReadsTheSameIn_%s', async (language, labels, expected) => {
    // 1.Arrange / 2.Act
    const alert = await resetWithARejectedCode(language, labels, 'password_reset_required');

    // 3.Assert
    expect(alert.textContent).toBe(expected);
  });

  it('testAskingForAnotherCodeGoesBackToTheFirstStepWithTheEmail', async () => {
    // 1.Arrange
    await resetWithARejectedCode('es', ES);

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Pedir otro código' }));

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Enviar código' })).toBeTruthy();
    expect(screen.getByLabelText('Email')).toHaveProperty('value', 'ada@example.com');
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('testThePasswordHintFollowsAConfigurationThatArrivesLate', () => {
    // 1.Arrange
    render(
      <MemoryRouter initialEntries={['/forgot-password?email=ada@example.com']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );

    // 2.Act
    act(() => useClientConfigStore.setState({
      config: {
        ...CLIENT_CONFIG_FALLBACK,
        user: { ...CLIENT_CONFIG_FALLBACK.user, registrationPasswordMinLength: 11 },
      },
      ready: true,
    }));

    // 3.Assert
    expect(screen.getByText('Usá entre 11 y 72 caracteres.')).toBeTruthy();
  });
});
