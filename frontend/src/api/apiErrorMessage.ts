import type { TFunction } from 'i18next';
import { ApiError } from './client';

/**
 * The text the API's own answer carries: the minutes of a 429's `Retry-After`, or the
 * `error.byCode.<code>` entry of the domain code. Null when the answer has neither.
 */
export function specificApiErrorMessage(t: TFunction, err: unknown): string | null {
  if (!(err instanceof ApiError)) return null;
  if (err.status === 429) return tooManyAttemptsMessage(t, err.retryAfterSeconds);
  if (!err.code) return null;
  return t(`error.byCode.${err.code}`, { defaultValue: '' }) || null;
}

export function apiErrorMessage(t: TFunction, err: unknown, fallbackKey = 'error.generic'): string {
  return specificApiErrorMessage(t, err) ?? t(fallbackKey);
}

/** A wrong, used or expired mailed code: the API answers it as any other wrong Basic credential. */
export function isRejectedCode(err: unknown): boolean {
  return err instanceof ApiError && err.code === 'invalid_credentials';
}

function tooManyAttemptsMessage(t: TFunction, retryAfterSeconds: number | undefined): string {
  if (!retryAfterSeconds) return t('error.tooManyAttempts');
  return t('error.tooManyAttemptsRetryIn', { count: Math.ceil(retryAfterSeconds / 60) });
}
