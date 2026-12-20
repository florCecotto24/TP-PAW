import type { TFunction } from 'i18next';
import { ApiError } from '../../api/client';

// Maps an API error to an i18n message. The backend puts the domain key in `code`
// (e.g. "user.verification.codeInvalid"); `message` is supporting, localized text.
// Looks up by `code` (falling back to `message`) and uses the generic message when there is no entry.
export function apiErrorMessage(t: TFunction, err: unknown): string {
  if (err instanceof ApiError) {
    if (err.status === 429) return tooManyAttemptsMessage(t, err.retryAfterSeconds);
    const key = err.code ?? err.body?.message;
    if (key) {
      const translated = t(`error.byCode.${key}`, { defaultValue: '' });
      if (translated) return translated;
    }
  }
  return t('error.generic') as string;
}

/** A wrong, used or expired mailed code: the API answers it as any other wrong Basic credential. */
export function isRejectedCode(err: unknown): boolean {
  return err instanceof ApiError && err.code === 'invalid_credentials';
}

function tooManyAttemptsMessage(t: TFunction, retryAfterSeconds: number | undefined): string {
  if (!retryAfterSeconds) return t('error.tooManyAttempts');
  return t('error.tooManyAttemptsRetryIn', { count: Math.ceil(retryAfterSeconds / 60) });
}
