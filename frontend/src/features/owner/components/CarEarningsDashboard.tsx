import { Button } from 'react-bootstrap';
import { useTranslation } from 'react-i18next';
import { formatCurrency } from '../../../api/format';
import { LoadingBlock } from '../../../components/ryden';
import { formatDateTime, resolveIntlLocale } from '../../../i18n/dateFormat';
import { useCarEarnings } from '../hooks';
import type { CarEarningsStatusCounts } from '../types';

export interface CarEarningsDashboardProps {
  earningsLink?: string;
}

const STATUS_BADGE_CLASSES: Record<keyof CarEarningsStatusCounts, string> = {
  pending: 'text-bg-warning text-dark',
  accepted: 'text-bg-primary',
  started: 'text-bg-info text-dark',
  finished: 'text-bg-success',
  cancelled: 'text-bg-secondary',
};

const STATUS_ORDER: readonly (keyof CarEarningsStatusCounts)[] = [
  'pending',
  'accepted',
  'started',
  'finished',
  'cancelled',
];

export default function CarEarningsDashboard({ earningsLink }: CarEarningsDashboardProps) {
  const { t, i18n } = useTranslation();
  const earningsQuery = useCarEarnings(earningsLink);

  if (!earningsLink) {
    return null;
  }

  const percentFormatter = new Intl.NumberFormat(resolveIntlLocale(i18n.language), {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  });

  const data = earningsQuery.data;
  const cancellationRate =
    data && data.totalReservations > 0
      ? (data.reservationsByStatus.cancelled / data.totalReservations) * 100
      : 0;

  return (
    <article className="card border-0 shadow-sm rounded-4 mb-4 bg-white">
      <div className="card-body p-4">
        <div className="d-flex align-items-center justify-content-between gap-2 flex-wrap mb-3">
          <div>
            <h2 className="h5 fw-semibold mb-1">{t('owner.earnings.title')}</h2>
            <p className="small text-secondary mb-0">{t('owner.earnings.subtitle')}</p>
          </div>
          {data ? (
            <span className="badge text-bg-light border">
              {t('owner.earnings.totalReservations', { count: data.totalReservations })}
            </span>
          ) : null}
        </div>

        {earningsQuery.isLoading ? (
          <LoadingBlock variant="inline" />
        ) : earningsQuery.isError || !data ? (
          <div
            className="alert alert-danger d-flex align-items-center justify-content-between gap-2 mb-0"
            role="alert"
          >
            <span>{t('owner.earnings.loadError')}</span>
            <Button
              type="button"
              variant="outline-danger"
              size="sm"
              onClick={() => void earningsQuery.refetch()}
            >
              {t('owner.earnings.retry')}
            </Button>
          </div>
        ) : (
          <>
            <div className="row g-3 mb-3">
              <div className="col-6 col-md-4">
                <div className="border rounded-3 p-3 h-100 bg-light-subtle">
                  <div className="small text-secondary mb-1">{t('owner.earnings.totalEarnings')}</div>
                  <div className="h5 fw-bold mb-0">{formatCurrency(data.totalEarnings)}</div>
                  <div className="small text-secondary mt-1">{t('owner.earnings.totalEarningsHint')}</div>
                </div>
              </div>
              <div className="col-6 col-md-4">
                <div className="border rounded-3 p-3 h-100 bg-light-subtle">
                  <div className="small text-secondary mb-1">{t('owner.earnings.pendingEarnings')}</div>
                  <div className="h5 fw-bold mb-0">{formatCurrency(data.pendingEarnings)}</div>
                  <div className="small text-secondary mt-1">{t('owner.earnings.pendingEarningsHint')}</div>
                </div>
              </div>
              <div className="col-6 col-md-4">
                <div className="border rounded-3 p-3 h-100 bg-light-subtle">
                  <div className="small text-secondary mb-1">{t('owner.earnings.totalDaysRented')}</div>
                  <div className="h5 fw-bold mb-0">{data.totalDaysRented}</div>
                </div>
              </div>
              <div className="col-6 col-md-4">
                <div className="border rounded-3 p-3 h-100 bg-light-subtle">
                  <div className="small text-secondary mb-1">{t('owner.earnings.reservationsThisMonth')}</div>
                  <div className="h5 fw-bold mb-0">{data.reservationsThisMonth}</div>
                </div>
              </div>
              <div className="col-6 col-md-4">
                <div className="border rounded-3 p-3 h-100 bg-light-subtle">
                  <div className="small text-secondary mb-1">{t('owner.earnings.cancellationRate')}</div>
                  <div className="h5 fw-bold mb-0">{`${percentFormatter.format(cancellationRate)}%`}</div>
                </div>
              </div>
              <div className="col-6 col-md-4">
                <div className="border rounded-3 p-3 h-100 bg-light-subtle">
                  <div className="small text-secondary mb-1">{t('owner.earnings.nextReservation')}</div>
                  <div className="small fw-semibold mb-0">
                    {data.nextReservationDate
                      ? formatDateTime(data.nextReservationDate, i18n.language)
                      : t('owner.earnings.noNextReservation')}
                  </div>
                </div>
              </div>
            </div>

            <div>
              <div className="small text-secondary mb-2">{t('owner.earnings.statusBreakdown')}</div>
              <div className="d-flex flex-wrap gap-2">
                {STATUS_ORDER.map((statusKey) => (
                  <span key={statusKey} className={`badge ${STATUS_BADGE_CLASSES[statusKey]}`}>
                    {`${t(`owner.earnings.statuses.${statusKey}`)}: ${data.reservationsByStatus[statusKey]}`}
                  </span>
                ))}
              </div>
            </div>
          </>
        )}
      </div>
    </article>
  );
}
