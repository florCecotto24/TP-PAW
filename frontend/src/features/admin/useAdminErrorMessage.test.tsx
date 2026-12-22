import { renderHook } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { ApiError } from '../../api/client';
import { useAdminErrorMessage } from './useAdminErrorMessage';

function messageOf(err: unknown): string {
  const { result } = renderHook(() => useAdminErrorMessage());
  return result.current(err);
}

describe('useAdminErrorMessage', () => {
  it('testATooManyAttemptsErrorSaysItsMinutes', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');
    const err = new ApiError(
      429,
      { status: 429, code: 'user.otp.attemptsExceeded' },
      new Headers({ 'Retry-After': '300' }),
    );

    // 2.Act / 3.Assert
    expect(messageOf(err)).toBe('Demasiados intentos. Probá de nuevo en 5 minutos.');
  });

  it('testAnErrorWithoutItsOwnTextShowsTheServerMessage', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');
    const err = new ApiError(409, { status: 409, code: 'something.unmapped', message: 'Ya existe.' });

    // 2.Act / 3.Assert
    expect(messageOf(err)).toBe('Ya existe.');
  });

  it('testAnErrorWithNoTextAtAllShowsItsStatusText', async () => {
    // 1.Arrange
    await i18n.changeLanguage('es');
    const err = new ApiError(404, { status: 404 });

    // 2.Act / 3.Assert
    expect(messageOf(err)).toBe(i18n.t('error.notFound'));
  });
});
