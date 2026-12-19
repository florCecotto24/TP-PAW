import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import VerifyEmailPage from './VerifyEmailPage';

describe('VerifyEmailPage', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    vi.unstubAllGlobals();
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
