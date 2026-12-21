import type { TFunction } from 'i18next';
import { ApiError } from '../../api/client';
import { apiErrorMessage } from '../../api/apiErrorMessage';
import { publishValidationMessage } from './publishCarValidation';

export function ownerErrorMessage(t: TFunction, err: unknown, fallbackKey: string): string {
  if (!(err instanceof ApiError)) return t(fallbackKey);
  const validation = publishValidationMessage(t, err.body?.errors?.[0]?.message);
  if (validation) return validation;
  if (err.status === 403) return apiErrorMessage(t, err, 'owner.errors.forbidden');
  if (err.status === 409) return apiErrorMessage(t, err, 'owner.errors.conflict');
  return apiErrorMessage(t, err, fallbackKey);
}
