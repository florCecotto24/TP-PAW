import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';

import { ApiError } from '../../../api/client';
import ForbiddenPage from '../../../pages/ForbiddenPage';
import NotFoundPage from '../../../pages/NotFoundPage';
import { paths } from '../../../routes/paths';

export interface ApiErrorViewProps {
  error: unknown;
  onRetry?: () => void;
  fallbackMessage?: string;
  backHref?: string;
  backLabel?: string;
}

function resolveMessage(
  t: ReturnType<typeof useTranslation>['t'],
  error: unknown,
  fallbackMessage?: string,
): string {
  if (error instanceof ApiError) {
    if (error.status === 0) {
      return t('error.network');
    }
    if (error.code) {
      const translated = t(`error.byCode.${error.code}`, { defaultValue: '' });
      if (translated) return translated;
    }
    return fallbackMessage ?? t('error.generic');
  }
  return t('error.network');
}

/** Maps API load errors to dedicated 404/403 views or a translated retryable error card. */
export default function ApiErrorView({
  error,
  onRetry,
  fallbackMessage,
  backHref,
  backLabel,
}: ApiErrorViewProps) {
  const { t } = useTranslation();

  if (error instanceof ApiError && error.status === 404) {
    return <NotFoundPage />;
  }
  if (error instanceof ApiError && error.status === 403) {
    return <ForbiddenPage />;
  }

  return (
    <section className="container py-5">
      <div className="card bg-white rounded-4 shadow-sm border-0 p-4 p-md-5 ryden-not-found" role="alert">
        <div className="ryden-not-found__icon" aria-hidden="true">
          <i className="bi bi-exclamation-triangle" />
        </div>
        <h1 className="h3 fw-bold mb-2">{t('apiError.title')}</h1>
        <p className="text-secondary mb-4">{resolveMessage(t, error, fallbackMessage)}</p>
        <div className="d-flex flex-wrap gap-2">
          {onRetry ? (
            <button type="button" className="btn btn-primary px-4 rounded-3" onClick={onRetry}>
              {t('apiError.retry')}
            </button>
          ) : null}
          <Link to={backHref ?? paths.home} className="btn btn-outline-secondary px-4 rounded-3">
            {backLabel ?? t('notFound.back')}
          </Link>
        </div>
      </div>
    </section>
  );
}
