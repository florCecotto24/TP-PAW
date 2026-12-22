import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { formatDateTime } from '../../../i18n/dateFormat';
import { formatCurrency } from '../../../api/format';
import { collectionQueryPath } from '../../../api/apiDiscovery';
import { MediaTypes } from '../../../api/mediaTypes';
import { pageIndexFromParams } from '../../../api/pageParam';
import { pageSizeFromLinks, totalPagesFromLinks } from '../../../api/pageLinksCache';
import { EmptyState, LoadingBlock } from '../../../components/ryden';
import { useClampedPage } from '../../../components/ryden/layout/useClampedPage';
import { statusBadgeClass } from '../../../components/ryden/reservation/ReservationCard';
import AdminPageHeader from '../components/AdminPageHeader';
import AdminPagination from '../components/AdminPagination';
import { idFromSelf, type ReservationSummaryDto } from '../types';
import { useAdminErrorMessage } from '../useAdminErrorMessage';
import { useAdminGuard } from '../useAdminGuard';
import { ADMIN_PAGE_SIZE, usePagedList } from '../usePagedList';
import { adminReservationChatTo } from '../../../routes/navigationState';

export default function AdminReservationsPage() {
  const { t, i18n } = useTranslation();
  const errorMessage = useAdminErrorMessage();
  const { isAdmin, loading: guardLoading } = useAdminGuard();
  // The page lives in the URL (?page=N, 0-based).
  const [searchParams] = useSearchParams();
  const pageIndex = pageIndexFromParams(searchParams);
  const listPath = guardLoading || !isAdmin ? '' : collectionQueryPath('reservations');
  const list = usePagedList<ReservationSummaryDto>(
    listPath,
    MediaTypes.reservationSummaryList,
    pageIndex + 1,
  );
  const effectivePageSize = pageSizeFromLinks(list.page, ADMIN_PAGE_SIZE);
  useClampedPage({
    pageIndex,
    totalPages: totalPagesFromLinks(list.page, effectivePageSize),
    ready: Boolean(listPath) && !list.loading && !list.error,
  });

  const displayError = list.error ? errorMessage(list.error) : null;

  return (
    <>
      <AdminPageHeader
        title={t('admin.reservations.title')}
        subtitle={t('admin.reservations.subtitle')}
      />

      {displayError ? <div className="alert alert-danger" role="alert">{displayError}</div> : null}
      {guardLoading || list.loading ? <LoadingBlock variant="page" className="py-4" /> : null}

      {!list.loading && list.items.length === 0 ? (
        <EmptyState icon="bi-calendar-check" title={t('admin.reservations.empty')} inCard />
      ) : null}

      {!list.loading && list.items.length > 0 ? (
        <div className="card ry-glass-flat rounded-4 overflow-hidden">
          <div className="table-responsive">
            <table className="table table-hover align-middle mb-0 admin-table admin-table--reservations">
              <thead>
                <tr>
                  <th scope="col">{t('admin.reservations.col.car')}</th>
                  <th scope="col">{t('admin.reservations.col.start')}</th>
                  <th scope="col">{t('admin.reservations.col.end')}</th>
                  <th scope="col">{t('admin.reservations.col.status')}</th>
                  <th scope="col" className="text-end">{t('admin.reservations.col.total')}</th>
                  <th scope="col" className="text-end admin-table__cell--wrap">{t('admin.reservations.col.actions')}</th>
                </tr>
              </thead>
              <tbody>
                {list.items.map((reservation) => {
                  const reservationId = idFromSelf(reservation.links);
                  return (
                    <tr key={reservation.links.self}>
                      <td className="admin-table__main" title={`${reservation.brandName} ${reservation.modelName}`}>
                        {reservation.brandName} {reservation.modelName}
                      </td>
                      <td>{formatDateTime(reservation.startDate, i18n.language)}</td>
                      <td>{formatDateTime(reservation.endDate, i18n.language)}</td>
                      <td>
                        <span className={`badge ${statusBadgeClass(reservation.status)}`}>
                          {t(`admin.reservations.statuses.${reservation.status}`)}
                        </span>
                      </td>
                      <td className="text-end">{formatCurrency(reservation.totalPrice)}</td>
                      <td className="text-end admin-table__cell--wrap">
                        {(() => {
                          const chatLink = adminReservationChatTo(
                            reservationId,
                            reservation.links.self,
                            reservation.links.messages,
                          );
                          return (
                            <Link
                              to={chatLink.pathname}
                              state={chatLink.state}
                              className="btn btn-outline-primary btn-sm"
                            >
                              {t('admin.reservations.actions.viewChat')}
                            </Link>
                          );
                        })()}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      ) : null}

      <AdminPagination total={list.page.total} pageSize={effectivePageSize} currentPage={pageIndex} />
    </>
  );
}
