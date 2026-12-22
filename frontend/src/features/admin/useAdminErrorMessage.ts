import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { ApiError } from '../../api/client';
import { specificApiErrorMessage } from '../../api/apiErrorMessage';

const STATUS_KEYS: Record<number, string> = {
  409: 'error.conflict',
  403: 'error.forbidden',
  404: 'error.notFound',
};

/**
 * Turns an API error into text for the ADMIN pages: the entry of its domain code in
 * `error.byCode.*`, else the message the server already localized, else a text for its status.
 */
export function useAdminErrorMessage(): (err: unknown) => string {
  const { t } = useTranslation();
  return useCallback(
    (err) => {
      if (!(err instanceof ApiError)) return t('error.generic');
      return (
        specificApiErrorMessage(t, err)
        || err.body?.message?.trim()
        || t(STATUS_KEYS[err.status] ?? 'error.generic')
      );
    },
    [t],
  );
}
