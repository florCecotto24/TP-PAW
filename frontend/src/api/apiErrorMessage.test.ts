import { describe, expect, it } from 'vitest';
import i18n from '../i18n';
import { ApiError } from './client';
import { apiErrorMessage } from './apiErrorMessage';

describe('apiErrorMessage', () => {
  const t = ((key: string, options?: { defaultValue?: string } | string) => {
    if (key === 'error.byCode.user.verification.codeInvalid') {
      return 'El código de verificación es inválido o expiró.';
    }
    if (key === 'error.generic') {
      return 'Ocurrió un error. Intentá de nuevo.';
    }
    if (typeof options === 'object' && options?.defaultValue !== undefined) {
      return options.defaultValue;
    }
    if (typeof options === 'string') {
      return options;
    }
    return key;
  }) as unknown as import('i18next').TFunction;

  it('testMapsVerificationCodeInvalidFromErrorDtoCode', () => {
    // 1.Arrange
    const err = new ApiError(401, {
      status: 401,
      code: 'user.verification.codeInvalid',
      message: 'Invalid or expired verification code.',
    });

    // 2.Act
    const message = apiErrorMessage(t, err);

    // 3.Assert
    expect(message).toBe('El código de verificación es inválido o expiró.');
  });

  it('testFallsBackToGenericWhenCodeUnknown', () => {
    // 1.Arrange
    const err = new ApiError(401, {
      status: 401,
      code: 'invalid_credentials',
      message: 'Invalid email or password.',
    });

    // 2.Act / 3.Assert
    expect(apiErrorMessage(t, err)).toBe('Ocurrió un error. Intentá de nuevo.');
  });

  it.each([
    ['es', 'Esta cuenta todavía no tiene contraseña.'],
    ['en', 'This account has no password yet.'],
  ])('testAnAccountWithoutAPasswordIsNamed (%s)', (locale, expected) => {
    // 1.Arrange
    const err = new ApiError(401, { status: 401, code: 'password_reset_required' });

    // 2.Act / 3.Assert
    expect(apiErrorMessage(i18n.getFixedT(locale), err)).toBe(expected);
  });

  it.each([
    ['es', '840', 'Demasiados intentos. Probá de nuevo en 14 minutos.'],
    ['es', '841', 'Demasiados intentos. Probá de nuevo en 15 minutos.'],
    ['es', '1', 'Demasiados intentos. Probá de nuevo en 1 minuto.'],
    ['en', '61', 'Too many attempts. Try again in 2 minutes.'],
    ['en', '60', 'Too many attempts. Try again in 1 minute.'],
  ])('testA429SaysTheMinutesOfRetryAfter (%s, %s)', (locale, retryAfter, expected) => {
    // 1.Arrange
    const err = new ApiError(
      429,
      { status: 429, code: 'otp_rate_limited', message: 'Too many attempts.' },
      new Headers({ 'Retry-After': retryAfter }),
    );

    // 2.Act / 3.Assert
    expect(apiErrorMessage(i18n.getFixedT(locale), err)).toBe(expected);
  });

  it.each([undefined, 'Fri, 18 Dec 2026 12:00:00 GMT', '0'])(
    'testA429WithoutUsableSecondsSaysAFewMinutes (%s)',
    (retryAfter) => {
      // 1.Arrange
      const headers = new Headers(retryAfter ? { 'Retry-After': retryAfter } : {});
      const err = new ApiError(429, { status: 429, code: 'user.otp.attemptsExceeded' }, headers);

      // 2.Act / 3.Assert
      expect(apiErrorMessage(i18n.getFixedT('es'), err)).toBe(
        'Demasiados intentos. Probá de nuevo en unos minutos.',
      );
    },
  );

  it('testAnErrorWithoutItsOwnTextFallsBackToTheGivenKey', () => {
    // 1.Arrange
    const err = new ApiError(500, { status: 500, code: 'something.unmapped' });

    // 2.Act / 3.Assert
    expect(apiErrorMessage(i18n.getFixedT('es'), err, 'owner.publish.errors.failed')).toBe(
      i18n.getFixedT('es')('owner.publish.errors.failed'),
    );
  });

  it('testACodeWithTextWinsOverTheGivenKey', () => {
    // 1.Arrange
    const err = new ApiError(401, { status: 401, code: 'password_reset_required' });

    // 2.Act / 3.Assert
    expect(apiErrorMessage(i18n.getFixedT('es'), err, 'owner.publish.errors.failed')).toBe(
      'Esta cuenta todavía no tiene contraseña.',
    );
  });
});
