import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import { CLIENT_CONFIG_FALLBACK, useClientConfigStore } from '../../api/clientConfig';
import i18n from '../../i18n';
import * as accountCodes from './accountCodes';
import ForgotResetPage from './ForgotResetPage';
import { rememberReturnTo } from './returnTo';

vi.mock('../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/apiDiscovery')>()),
  getCollectionPath: (name: string) => `/${name}`,
}));

function LocationProbe() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output data-testid="location">{location.pathname + location.search}</output>
      <button type="button" onClick={() => navigate(-1)}>
        history back
      </button>
    </>
  );
}

describe('ForgotResetPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    cleanup();
    await i18n.changeLanguage('es');
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    localStorage.clear();
    useClientConfigStore.setState({ config: null, ready: false });
  });

  it('testTheConfirmationOfTheSentCodeSaysTheConfiguredMinutes', async () => {
    // 1.Arrange
    useClientConfigStore.setState({
      config: { ...CLIENT_CONFIG_FALLBACK, user: { ...CLIENT_CONFIG_FALLBACK.user, otpCodeTtlMinutes: 7 } },
      ready: true,
    });
    vi.stubGlobal('fetch', async () => new Response(null, { status: 204 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Enviar código' }));

    // 3.Assert
    expect(
      await screen.findByText(/Si hay una cuenta con ese email, te mandamos un código que vale 7 min\./),
    ).toBeTruthy();
  });

  it('testTheConfirmationOfTheSentCodeLinksToTheEmailVerification', async () => {
    // 1.Arrange — the answer is the same for an unverified account, so the page says what to do then.
    vi.stubGlobal('fetch', async () => new Response(null, { status: 204 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Enviar código' }));

    // 3.Assert
    expect(await screen.findByRole('link', { name: 'Verificar mi email' })).toHaveProperty(
      'href',
      expect.stringMatching(/\/verify-email$/),
    );
  });

  it('testSendingTheCodeMovesToTheResetStepInTheUrl', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () => new Response(null, { status: 204 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <ForgotResetPage />
        <LocationProbe />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Enviar código' }));
    await screen.findByLabelText('Código de recuperación');

    // 3.Assert
    expect(screen.getByTestId('location').textContent).toBe('/forgot-password?step=reset');
    expect(screen.getByLabelText('Email')).toHaveProperty('value', 'ada@example.com');
  });

  it('testBackFromTheResetStepShowsTheRequestStep', async () => {
    // 1.Arrange
    render(
      <MemoryRouter
        initialEntries={[{ pathname: '/forgot-password' }, { pathname: '/forgot-password', search: '?step=reset' }]}
        initialIndex={1}
      >
        <ForgotResetPage />
        <LocationProbe />
      </MemoryRouter>,
    );
    await screen.findByLabelText('Código de recuperación');

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'history back' }));

    // 3.Assert
    expect(await screen.findByRole('button', { name: 'Enviar código' })).toBeTruthy();
    expect(screen.getByTestId('location').textContent).toBe('/forgot-password');
  });

  it('testIHaveACodeIsOfferedWithoutSendingOne', () => {
    // 1.Arrange / 2.Act
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Ya tengo un código' })).toBeTruthy();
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
    vi.stubGlobal('fetch', async () =>
      new Response(JSON.stringify({ status: 429, code: 'user.otp.attemptsExceeded' }), {
        status: 429,
        headers: retryAfter,
      }));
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

  async function resetWithARejectedCode(
    language: string,
    labels: Record<string, string>,
    code = 'invalid_credentials',
  ) {
    await i18n.changeLanguage(language);
    // The Basic email:code probe is the request that rejects the code.
    vi.stubGlobal('fetch', async () => new Response(JSON.stringify({ status: 401, code }), { status: 401 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password?step=reset']}>
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText(labels.email), { target: { value: 'ada@example.com' } });
    fireEvent.change(screen.getByLabelText(labels.code), { target: { value: '000000' } });
    fireEvent.change(screen.getByLabelText(labels.password), { target: { value: 'una-clave-larga' } });
    fireEvent.change(screen.getByLabelText(labels.confirm), { target: { value: 'una-clave-larga' } });
    fireEvent.click(screen.getByRole('button', { name: labels.submit }));
    return screen.findByRole('alert');
  }

  const ES = {
    email: 'Email',
    code: 'Código de recuperación',
    password: 'Nueva contraseña',
    confirm: 'Confirmar nueva contraseña',
    submit: 'Restablecer contraseña',
  };
  const EN = {
    email: 'Email',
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
      <MemoryRouter initialEntries={['/forgot-password?step=reset']}>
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

  function LocationOutput() {
    const location = useLocation();
    return <output aria-label="location">{location.pathname}{location.search}</output>;
  }

  it('testResetPasswordReturnsToStateDestination', async () => {
    // 1.Arrange
    vi.spyOn(accountCodes, 'resetPasswordAndSignIn').mockResolvedValue(undefined);
    render(
      <MemoryRouter initialEntries={[{ pathname: '/forgot-password', search: '?step=reset', state: { from: '/cars/42' } }]}>
        <Routes>
          <Route path="/forgot-password" element={<ForgotResetPage />} />
          <Route path="/cars/42" element={<LocationOutput />} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });
    fireEvent.change(screen.getByLabelText('Código de recuperación'), { target: { value: '123456' } });
    fireEvent.change(screen.getByLabelText('Nueva contraseña'), { target: { value: 'una-clave-larga' } });
    fireEvent.change(screen.getByLabelText('Confirmar nueva contraseña'), { target: { value: 'una-clave-larga' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Restablecer contraseña' }));

    // 3.Assert
    expect(await screen.findByLabelText('location')).toHaveTextContent('/cars/42');
  });

  it('testResetPasswordReturnsToRememberedDestinationInNewTab', async () => {
    // 1.Arrange
    rememberReturnTo('/cars/99');
    vi.spyOn(accountCodes, 'resetPasswordAndSignIn').mockResolvedValue(undefined);
    render(
      <MemoryRouter initialEntries={['/forgot-password?step=reset']}>
        <Routes>
          <Route path="/forgot-password" element={<ForgotResetPage />} />
          <Route path="/cars/99" element={<LocationOutput />} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });
    fireEvent.change(screen.getByLabelText('Código de recuperación'), { target: { value: '123456' } });
    fireEvent.change(screen.getByLabelText('Nueva contraseña'), { target: { value: 'una-clave-larga' } });
    fireEvent.change(screen.getByLabelText('Confirmar nueva contraseña'), { target: { value: 'una-clave-larga' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Restablecer contraseña' }));

    // 3.Assert
    expect(await screen.findByLabelText('location')).toHaveTextContent('/cars/99');
  });

  it('testClickingHaveCodeUpdatesStepQueryParam', async () => {
    // 1.Arrange
    vi.stubGlobal('fetch', async () => new Response(null, { status: 204 }));
    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <LocationOutput />
        <ForgotResetPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText('Email'), { target: { value: 'ada@example.com' } });
    fireEvent.click(screen.getByRole('button', { name: 'Enviar código' }));

    // 2.Act
    fireEvent.click(await screen.findByRole('button', { name: 'Ya tengo un código' }));

    // 3.Assert
    expect(screen.getByLabelText('location')).toHaveTextContent('/forgot-password?step=reset');
  });
});
