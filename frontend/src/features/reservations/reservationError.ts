import type { TFunction } from 'i18next';
import { ApiError } from '../../api/client';
import { apiErrorMessage } from '../../api/apiErrorMessage';

const ACTION_ERROR_BY_STATUS: Record<number, string> = {
  409: 'conflict',
  403: 'forbidden',
  400: 'validation',
};

export function reservationActionError(
  t: TFunction,
  err: unknown,
  section: 'new' | 'detail',
): string {
  const byStatus = err instanceof ApiError ? ACTION_ERROR_BY_STATUS[err.status] : undefined;
  return apiErrorMessage(t, err, `res.${section}.actionError.${byStatus ?? 'generic'}`);
}

export function receiptUploadError(t: TFunction, err: unknown): string {
  return apiErrorMessage(t, err, 'res.confirmation.uploadError');
}

/** A reservation list that failed to load: what the API says, else the list's own message. */
export function reservationListError(t: TFunction, err: unknown): string {
  return apiErrorMessage(t, err, 'res.list.error');
}
