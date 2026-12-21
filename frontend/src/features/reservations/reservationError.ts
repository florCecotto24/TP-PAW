import type { TFunction } from 'i18next';
import { ApiError } from '../../api/client';
import { apiErrorMessage } from '../auth/errorMessage';

/** Mapea errores de acciones de reserva a copy i18n del área. */
export function reservationActionError(
  t: TFunction,
  err: unknown,
  section: 'new' | 'detail',
): string {
  if (err instanceof ApiError) {
    const fromBody = apiErrorMessage(t, err);
    if (fromBody !== t('error.generic')) return fromBody;
    if (err.status === 409) return t(`res.${section}.actionError.conflict`);
    if (err.status === 403) return t(`res.${section}.actionError.forbidden`);
    if (err.status === 400) return t(`res.${section}.actionError.validation`);
  }
  return t(`res.${section}.actionError.generic`);
}

/**
 * The message of a reservation list that failed to load: what the API says when it names the problem with a
 * translated code, else the list's own generic message.
 */
export function reservationListError(t: TFunction, err: unknown): string {
  const fromBody = apiErrorMessage(t, err);
  return fromBody !== t('error.generic') ? fromBody : t('res.list.error');
}
