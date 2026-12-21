import { useEffect } from 'react';
import { useTranslation } from 'react-i18next';
import Button from '../components/ryden/primitives/Button';
import { paths } from '../routes/paths';

/** Shown when an authenticated user lacks permission to access a page or resource (403). */
export default function ForbiddenPage() {
  const { t, i18n } = useTranslation();

  useEffect(() => {
    document.title = `${t('title.forbidden')} · ${t('app.name')}`;
  }, [t, i18n.language]);

  return (
    <section className="container py-5">
      <div className="card bg-white rounded-4 shadow-sm border-0 p-4 p-md-5 ryden-not-found" role="alert">
        <div className="ryden-not-found__icon" aria-hidden="true">
          <i className="bi bi-shield-lock" />
        </div>
        <h1 className="h3 fw-bold mb-2">{t('forbidden.title')}</h1>
        <p className="text-secondary mb-4">{t('forbidden.message')}</p>
        <Button text={t('forbidden.back')} href={paths.home} cssClass="btn-primary px-4 rounded-3" />
      </div>
    </section>
  );
}
