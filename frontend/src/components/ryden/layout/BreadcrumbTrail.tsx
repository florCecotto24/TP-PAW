import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { isAppLinkTarget, type AppLinkTarget } from '../../../routes/navigationState';

export interface BreadcrumbTrailProps {
  currentLabel: string;
  homeLabel?: string;
  homeHref?: string;
  midLabel?: string;
  midHref?: string | AppLinkTarget;
  mid2Label?: string;
  mid2Href?: string | AppLinkTarget;
  showHome?: boolean;
}

export default function BreadcrumbTrail({
  currentLabel,
  homeLabel,
  homeHref = '/',
  midLabel,
  midHref,
  mid2Label,
  mid2Href,
  showHome = true,
}: BreadcrumbTrailProps) {
  const { t } = useTranslation();
  const resolvedHomeLabel = homeLabel ?? t('breadcrumb.home');

  function CrumbLink({ href, label }: { href: string | AppLinkTarget; label: string }) {
    const pathname = isAppLinkTarget(href) ? href.pathname : href;
    const state = isAppLinkTarget(href) ? href.state : undefined;
    const internal = pathname.startsWith('/') && !pathname.startsWith('//');
    if (internal) {
      return (
        <Link to={pathname} state={state}>
          {label}
        </Link>
      );
    }
    return (
      <a href={pathname}>
        {label}
      </a>
    );
  }

  return (
    <nav aria-label={t('breadcrumb.aria')} style={{ overflow: 'hidden' }}>
      <ol className="breadcrumb mb-2 small" style={{ flexWrap: 'nowrap', overflow: 'hidden' }}>
        {showHome ? (
          <li className="breadcrumb-item flex-shrink-0">
            <CrumbLink href={homeHref} label={resolvedHomeLabel} />
          </li>
        ) : null}
        {midLabel ? (
          <li className="breadcrumb-item ryden-text-fade-end" title={midLabel}>
            {midHref ? <CrumbLink href={midHref} label={midLabel} /> : midLabel}
          </li>
        ) : null}
        {mid2Label ? (
          <li className="breadcrumb-item ryden-text-fade-end" title={mid2Label}>
            {mid2Href ? <CrumbLink href={mid2Href} label={mid2Label} /> : mid2Label}
          </li>
        ) : null}
        <li
          className="breadcrumb-item active fw-semibold text-body-emphasis ryden-text-fade-end"
          aria-current="page"
          title={currentLabel}
          style={{ flex: '1 1 auto', minWidth: 0 }}
        >
          {currentLabel}
        </li>
      </ol>
    </nav>
  );
}
