import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';

export interface PaginationProps {
  /** Página actual (0-based). */
  currentPage: number;
  totalPages: number;
  baseUrl: string;
  pageParam?: string;
  sortParam?: string;
  sortParamName?: string;
}

function buildInternalPageTo(
  baseUrl: string,
  page: number,
  pageParam: string,
  sortParam?: string,
  sortParamName = 'sort',
): string {
  const [path, query = ''] = baseUrl.split('?');
  const qs = new URLSearchParams(query);
  qs.set(pageParam, String(page));
  if (sortParam) {
    qs.set(sortParamName, sortParam);
  } else {
    qs.delete(sortParamName);
  }
  const serialized = qs.toString();
  return serialized ? `${path}?${serialized}` : path;
}

function buildPageHref(
  baseUrl: string,
  page: number,
  pageParam: string,
  sortSuffix: string,
): string {
  const sep = baseUrl.includes('?') ? '&' : '?';
  return `${baseUrl}${sep}${pageParam}=${page}${sortSuffix}`;
}

/**
 * Mirror of {@code ryden:pagination}: first, previous, a page window with ellipses, next, last and
 * "Page X of Y".
 */
export default function Pagination({
  currentPage,
  totalPages,
  baseUrl,
  pageParam = 'page',
  sortParam,
  sortParamName = 'sort',
}: PaginationProps) {
  const { t } = useTranslation();

  if (totalPages <= 1) return null;

  const sortSuffix = sortParam ? `&${sortParamName}=${encodeURIComponent(sortParam)}` : '';
  const windowStart = Math.max(0, currentPage - 2);
  const windowEnd = Math.min(totalPages - 1, currentPage + 2);

  const pages: number[] = [];
  for (let p = windowStart; p <= windowEnd; p++) pages.push(p);

  const PageLink = ({
    page,
    label,
    className,
    children,
  }: {
    page: number;
    label: string;
    className: string;
    children: ReactNode;
  }) => {
    const internal = baseUrl.startsWith('/') && !baseUrl.includes('://');
    if (internal) {
      return (
        <Link
          to={buildInternalPageTo(baseUrl, page, pageParam, sortParam, sortParamName)}
          className={className}
          aria-label={label}
        >
          {children}
        </Link>
      );
    }
    const href = buildPageHref(baseUrl, page, pageParam, sortSuffix);
    return (
      <a href={href} className={className} aria-label={label}>
        {children}
      </a>
    );
  };

  const ArrowItem = ({ page, enabled, label, icon }: { page: number; enabled: boolean; label: string; icon: string }) => (
    <li>
      {enabled ? (
        <PageLink page={page} label={label} className="ry-page-btn">
          <i className={`bi bi-${icon}`} aria-hidden="true"></i>
        </PageLink>
      ) : (
        <button type="button" className="ry-page-btn" aria-label={label} disabled>
          <i className={`bi bi-${icon}`} aria-hidden="true"></i>
        </button>
      )}
    </li>
  );

  const NumberItem = ({ page }: { page: number }) => (
    <li>
      {page === currentPage ? (
        <span className="ry-page-btn ry-page-btn--number ry-page-btn--current" aria-current="page">
          {page + 1}
        </span>
      ) : (
        <PageLink
          page={page}
          label={t('pagination.pageAria', { page: page + 1 })}
          className="ry-page-btn ry-page-btn--number"
        >
          {page + 1}
        </PageLink>
      )}
    </li>
  );

  const Ellipsis = () => (
    <li className="ry-pagination__gap" aria-hidden="true">
      &hellip;
    </li>
  );

  const hasPrev = currentPage > 0;
  const hasNext = currentPage < totalPages - 1;

  return (
    <nav aria-label={t('pagination.navAria')} className="ry-pagination mt-4">
      <ul className="ry-pagination__list">
        <ArrowItem page={0} enabled={hasPrev} label={t('pagination.first')} icon="chevron-double-left" />
        <ArrowItem page={currentPage - 1} enabled={hasPrev} label={t('pagination.prev')} icon="chevron-left" />
        {windowStart > 0 ? <NumberItem page={0} /> : null}
        {windowStart > 1 ? <Ellipsis /> : null}
        {pages.map((p) => (
          <NumberItem key={p} page={p} />
        ))}
        {windowEnd < totalPages - 2 ? <Ellipsis /> : null}
        {windowEnd < totalPages - 1 ? <NumberItem page={totalPages - 1} /> : null}
        <ArrowItem page={currentPage + 1} enabled={hasNext} label={t('pagination.next')} icon="chevron-right" />
        <ArrowItem page={totalPages - 1} enabled={hasNext} label={t('pagination.last')} icon="chevron-double-right" />
      </ul>
      <p className="ry-pagination__status">
        {t('pagination.status', { page: currentPage + 1, total: totalPages })}
      </p>
    </nav>
  );
}
