import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { paths } from '../routes/paths';

/** Error boundary of the routes: a render error or a lazy chunk that failed to load. No details on screen. */
export default function RouteErrorPage() {
  const { t, i18n } = useTranslation();

  useEffect(() => {
    document.title = `${t('title.error')} · ${t('app.name')}`;
  }, [t, i18n.language]);

  return (
    <section className="container py-5">
      <div className="card bg-white rounded-4 shadow-sm border-0 p-4 p-md-5 ryden-not-found" role="alert">
        <div className="ryden-not-found__icon" aria-hidden="true">
          <i className="bi bi-exclamation-triangle" />
        </div>
        <h1 className="h3 fw-bold mb-2">{t('routeError.title')}</h1>
        <p className="text-secondary mb-4">{t('routeError.message')}</p>
        <div className="d-flex flex-wrap gap-2">
          {/* Reloading also fetches a lazy chunk that failed after a new deploy. */}
          <button type="button" className="btn btn-primary px-4 rounded-3" onClick={() => window.location.reload()}>
            {t('routeError.retry')}
          </button>
          <Link to={paths.home} className="btn btn-outline-secondary px-4 rounded-3">
            {t('routeError.home')}
          </Link>
        </div>
      </div>
    </section>
  );
}
