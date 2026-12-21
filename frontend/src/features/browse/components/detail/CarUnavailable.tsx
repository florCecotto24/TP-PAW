import { useTranslation } from 'react-i18next';
import { Button } from '../../../../components/ryden';
import { paths } from '../../../../routes/paths';

/** A car the viewer cannot see: the API answers 404 for paused, deactivated and missing listings alike. */
export default function CarUnavailable() {
  const { t } = useTranslation();
  return (
    <section className="container py-5">
      <div className="card ry-glass-flat rounded-4 p-4 p-md-5 ryden-not-found">
        <div className="ryden-not-found__icon" aria-hidden="true">
          <i className="bi bi-compass" />
        </div>
        <h1 className="h3 fw-bold mb-2">{t('browse.detail.unavailableTitle')}</h1>
        <p className="text-secondary mb-4">{t('browse.detail.unavailableMessage')}</p>
        <Button
          text={t('browse.detail.backToSearch')}
          href={paths.search}
          cssClass="btn-primary px-4 rounded-3"
        />
      </div>
    </section>
  );
}
