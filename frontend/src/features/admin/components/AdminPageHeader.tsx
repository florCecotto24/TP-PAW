import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { BreadcrumbTrail } from '../../../components/ryden';
import { paths } from '../../../routes/paths';

interface AdminPageHeaderProps {
  title: string;
  subtitle?: string;
  actions?: ReactNode;
  /**
   * Section above the current page (e.g. Usuarios → Crear Admin, Reservas → Chat). Only these
   * deeper pages show a breadcrumb: on a section's own page the bar already says where you are.
   */
  midLabel?: string;
  midHref?: string;
}

export default function AdminPageHeader({
  title,
  subtitle,
  actions,
  midLabel,
  midHref,
}: AdminPageHeaderProps) {
  const { t } = useTranslation();

  return (
    <div className="mb-4">
      {midLabel ? (
        <BreadcrumbTrail
          homeLabel={t('admin.panel.title')}
          homeHref={paths.admin.panel}
          midLabel={midLabel}
          midHref={midHref}
          currentLabel={title}
        />
      ) : null}
      <header className="d-flex flex-wrap align-items-end justify-content-between gap-3">
        <div>
          <h1 className="h3 fw-bold mb-1">{title}</h1>
          {subtitle ? <p className="text-secondary mb-0">{subtitle}</p> : null}
        </div>
        {actions}
      </header>
    </div>
  );
}
