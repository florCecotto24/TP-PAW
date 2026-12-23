import { useLocation, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { PAGE_PARAM, pagelessUrl, totalPagesOf } from '../../../api/pageParam';
import { Pagination } from '../../../components/ryden';

interface AdminPaginationProps {
  /** `X-Total-Count` of the list; nothing is shown while it is unknown. */
  total: number | undefined;
  pageSize: number;
  /** Page in the URL, 0-based. */
  currentPage: number;
  pageParam?: string;
  /** Text of the total, when the list does not page over the rows it shows. */
  totalKey?: string;
}

/** Total of an admin list plus the shared pagination: each page is a link, so a history entry. */
export default function AdminPagination({
  total,
  pageSize,
  currentPage,
  pageParam = PAGE_PARAM,
  totalKey = 'admin.common.total',
}: AdminPaginationProps) {
  const { t } = useTranslation();
  const { pathname } = useLocation();
  const [searchParams] = useSearchParams();

  if (total == null) return null;

  return (
    <div className="mt-3">
      <p className="text-secondary small mb-0">{t(totalKey, { count: total })}</p>
      <Pagination
        currentPage={currentPage}
        totalPages={totalPagesOf(total, pageSize)}
        baseUrl={pagelessUrl(pathname, searchParams, pageParam)}
        pageParam={pageParam}
      />
    </div>
  );
}
