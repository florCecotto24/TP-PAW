import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { paths } from '../../../routes/paths';
import { adminSections } from '../sections';

export default function AdminPanelPage() {
  const { t } = useTranslation();
  return (
    <>
      <header className="d-flex flex-wrap align-items-center justify-content-between gap-3 mb-4">
        <h1 className="h3 fw-bold mb-0">{t('admin.panel.title')}</h1>
        <Link to={paths.admin.createAdmin} className="btn btn-primary btn-sm">
          <i className="bi bi-person-plus-fill me-1" aria-hidden="true" />
          {t('admin.panel.createAdmin')}
        </Link>
      </header>

      <div className="row g-4">
        {adminSections.map((section) => (
          <div key={section.to} className="col-md-6">
            <Link to={section.to} className="card ry-glass-flat rounded-4 admin-nav-card h-100 text-decoration-none">
              <div className="card-body p-4 d-flex align-items-center gap-3">
                <div className="admin-nav-card__icon-wrap">
                  <i className={`bi ${section.icon}`} aria-hidden="true" />
                </div>
                <div className="flex-grow-1">
                  <h2 className="h5 fw-semibold mb-1">{t(section.titleKey)}</h2>
                  <p className="text-muted small mb-0">{t(section.descKey)}</p>
                </div>
                <i className="bi bi-chevron-right text-muted admin-nav-card__arrow" aria-hidden="true" />
              </div>
            </Link>
          </div>
        ))}
      </div>
    </>
  );
}
