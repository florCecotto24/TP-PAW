import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useClientConfig } from '../../../api/clientConfig';
import { formatCurrency } from '../../../api/format';
import { DetailReservationPanel, LoadingBlock } from '../../../components/ryden';
import { newReservation } from '../../../routes/paths';
import { hrefToRelativeApiPath, idFromUri } from '../../../api/uri';
import type { NewReservationLocationState } from '../../../routes/navigationState';
import {
  applyRangeProjection,
  dayStartFromYmd,
  hasCompleteRange,
  initialDefaultDates,
  isMaxBillableViolated,
  isMinRentalDaysViolated,
  toBookableSegments,
} from '../detailReservationFormLogic';
import { useCarBookableSegments, useNeighborhoods } from '../hooks';
import DetailReservationInlineCalendar from './DetailReservationInlineCalendar';

export interface DetailReservationFormProps {
  bookableSegmentsLink?: string;
  carId: number;
  carSelf?: string;
  carName: string;
  dailyPrice: number;
  priceFrom?: boolean;
  isOwnerRequesting: boolean;
  minimumRentalDays?: number | null;
}

function parseInitialDates(fromParam?: string, untilParam?: string): Date[] {
  const out: Date[] = [];
  const d1 = fromParam ? dayStartFromYmd(fromParam) : null;
  const d2 = untilParam ? dayStartFromYmd(untilParam) : null;
  if (d1) out.push(d1);
  if (d2) out.push(d2);
  return out;
}

export default function DetailReservationForm({
  bookableSegmentsLink,
  carId,
  carSelf,
  carName,
  isOwnerRequesting,
  minimumRentalDays,
}: DetailReservationFormProps) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const maxBillableDays = useClientConfig().maxBillableDays;
  const segmentsQuery = useCarBookableSegments(bookableSegmentsLink);
  const neighborhoodsQuery = useNeighborhoods();

  const fromParam = searchParams.get('from') ?? undefined;
  const untilParam = searchParams.get('until') ?? undefined;
  const searchNbIds = useMemo(() => {
    const raw = searchParams.getAll('searchNbId');
    return raw.map(Number).filter((n) => Number.isFinite(n));
  }, [searchParams]);

  const searchNeighborhoodUris = useMemo(() => {
    if (searchNbIds.length === 0) return [];
    const wanted = new Set(searchNbIds.map(String));
    return (neighborhoodsQuery.data ?? [])
      .filter((n) => {
        const nid = idFromUri(n.links?.self);
        return nid != null && wanted.has(nid);
      })
      .map((n) => n.links.self);
  }, [neighborhoodsQuery.data, searchNbIds]);

  const segments = useMemo(() => toBookableSegments(segmentsQuery.data), [segmentsQuery.data]);

  const urlDefaultDates = useMemo(
    () => parseInitialDates(fromParam, untilParam),
    [fromParam, untilParam],
  );

  const nbDefaultDates = useMemo(
    () => (urlDefaultDates.length === 0 ? initialDefaultDates(segments, searchNeighborhoodUris) : []),
    [segments, searchNeighborhoodUris, urlDefaultDates.length],
  );

  const initialDates = urlDefaultDates.length > 0 ? urlDefaultDates : nbDefaultDates;

  const [projection, setProjection] = useState(() =>
    applyRangeProjection([], segments),
  );
  const [showDateAlert, setShowDateAlert] = useState(false);

  useEffect(() => {
    if (initialDates.length > 0 && segments.length > 0) {
      setProjection(applyRangeProjection(initialDates, segments));
    }
  }, [initialDates, segments]);

  const onCalendarChange = useCallback(
    (dates: Date[]) => {
      setProjection(applyRangeProjection(dates, segments));
      setShowDateAlert(false);
    },
    [segments],
  );

  const maxViolated = isMaxBillableViolated(
    projection.fromDateTime,
    projection.untilDateTime,
    maxBillableDays,
  );
  const minViolated = isMinRentalDaysViolated(
    projection.fromDateTime,
    projection.untilDateTime,
    minimumRentalDays,
  );
  const submitDisabled = maxViolated || minViolated;

  const minRentalDaysAlert =
    minViolated && minimumRentalDays != null && minimumRentalDays > 1
      ? t('validation.reservationForm.minRentalDays', { count: minimumRentalDays })
      : null;

  const totalLabel =
    projection.total != null
      ? formatCurrency(projection.total)
      : null;

  const onSubmit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (
      !hasCompleteRange(projection.fromDateTime, projection.untilDateTime) ||
      maxViolated ||
      minViolated
    ) {
      setShowDateAlert(!hasCompleteRange(projection.fromDateTime, projection.untilDateTime));
      return;
    }
    // Only what the next page can't derive: the car and the dates. It prices them itself.
    const params = new URLSearchParams({
      fromDateTime: projection.fromDateTime,
      untilDateTime: projection.untilDateTime,
    });
    if (carSelf) {
      params.set('self', hrefToRelativeApiPath(carSelf));
    }
    navigate(
      { pathname: newReservation(carId), search: `?${params.toString()}` },
      { state: (carSelf ? { carSelf } : {}) satisfies NewReservationLocationState },
    );
  };

  const defaultMonth = searchParams.get('flexMonth') ?? undefined;

  return (
    <DetailReservationPanel
      carId={carId}
      carName={carName}
      dailyPrice={0}
      maxBillableDays={maxBillableDays}
      isOwnerRequesting={isOwnerRequesting}
      minimumRentalDays={minimumRentalDays}
      calendarSlot={
        segmentsQuery.isLoading ? (
          <LoadingBlock variant="inline" />
        ) : (
          <DetailReservationInlineCalendar
            segments={segments}
            defaultDates={initialDates}
            defaultMonth={defaultMonth}
            locale={i18n.language}
            onChange={onCalendarChange}
          />
        )
      }
      fromDateTime={projection.fromDateTime}
      untilDateTime={projection.untilDateTime}
      reservationTotal={projection.total != null ? String(projection.total) : ''}
      pickupTimeLabel={projection.pickupTimeLabel}
      returnTimeLabel={projection.returnTimeLabel}
      pickupLocationLabel={projection.pickupLocationLabel}
      returnLocationLabel={projection.returnLocationLabel}
      totalAmount={totalLabel}
      showPricingSummary={projection.showPricing}
      showDateAlert={showDateAlert}
      showMaxBillableAlert={maxViolated}
      minRentalDaysAlert={minRentalDaysAlert}
      submitDisabled={submitDisabled}
      onSubmit={onSubmit}
    />
  );
}
