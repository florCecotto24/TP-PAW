import { useTranslation } from 'react-i18next';
import { LoadingBlock } from '../../../../components/ryden';
import { formatCurrency } from '../../../../api/format';
import { formatDateRange, wallTodayYmd } from '../../../../i18n/dateFormat';
import type { BookableSegmentDto } from '../../hooks';

export interface DetailAvailabilityListProps {
  segments: BookableSegmentDto[];
  loading: boolean;
  failed: boolean;
}

/** The segments carry wall-clock "HH:mm" times, not instants: shown as they come. */
function wallTime(value: string | null): string {
  return value ?? '—';
}

export default function DetailAvailabilityList({ segments, loading, failed }: DetailAvailabilityListProps) {
  const { t, i18n } = useTranslation();
  const today = wallTodayYmd();
  const upcoming = segments.filter((s) => s.to >= today);

  return (
    <section className="ry-detail-panel ry-glass-flat" aria-labelledby="detail-availability-title">
      <div className="ry-detail-panel__intro">
        <h2 className="ry-detail-panel__title" id="detail-availability-title">
          {t('browse.detail.availability')}
        </h2>
        <p className="ry-detail-panel__lead">{t('browse.detail.availabilityIntro')}</p>
      </div>
      {loading ? <LoadingBlock variant="inline" /> : null}
      {!loading && upcoming.length === 0 ? (
        <p className="ry-detail-panel__lead">
          {t(failed ? 'browse.detail.availabilityError' : 'browse.detail.noAvailability')}
        </p>
      ) : null}
      {upcoming.length > 0 ? (
        <ul className="ry-period-list">
          {upcoming.map((segment) => (
            <li className="ry-period" key={`${segment.from}-${segment.to}`}>
              <span className="ry-period__when">
                <span className="ry-period__dates">
                  {formatDateRange(segment.from, segment.to, i18n.language)}
                </span>
                <span className="ry-period__times">
                  <i className="bi bi-clock" aria-hidden="true"></i>
                  {t('browse.detail.pickupReturn', {
                    pickup: wallTime(segment.checkInTime),
                    return: wallTime(segment.checkOutTime),
                  })}
                </span>
              </span>
              <span className="ry-period__place">
                <i className="bi bi-geo-alt" aria-hidden="true"></i>
                {segment.location}
              </span>
              {segment.dayPrice != null ? (
                <span className="ry-period__price">
                  {formatCurrency(segment.dayPrice)}{' '}
                  <span className="ry-period__per">/ {t('browse.detail.perDay')}</span>
                </span>
              ) : null}
            </li>
          ))}
        </ul>
      ) : null}
    </section>
  );
}
