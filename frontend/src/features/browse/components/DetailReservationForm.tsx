import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useClientConfig } from '../../../api/clientConfig';
import { DetailReservationPanel, LoadingBlock } from '../../../components/ryden';
import { newReservation } from '../../../routes/paths';
import { hrefToRelativeApiPath } from '../../../api/uri';
import type { NewReservationLocationState } from '../../../routes/navigationState';
import {
  applyRangeProjection,
  areBookableDates,
  dayStartFromYmd,
  groupTotalByPrice,
  hasCompleteRange,
  isMaxBillableViolated,
  isMinRentalDaysViolated,
  toBookableSegments,
  type ReservationBlockReason,
} from '../detailReservationFormLogic';
import { useCarBookableSegments, useCarPriceInsight } from '../hooks';
import DetailReservationInlineCalendar from './DetailReservationInlineCalendar';
import { useStickyFit } from './detail/useStickyFit';

export interface BookingRangeSummary {
  fromDateTime: string;
  untilDateTime: string;
  days: number;
  total: number;
}

export interface DetailReservationFormProps {
  bookableSegmentsLink?: string;
  priceInsightLink?: string;
  carId: number;
  carSelf?: string;
  carName: string;
  dailyPrice: number | null;
  priceFrom?: boolean;
  blockReason: ReservationBlockReason | null;
  similarHref?: string;
  minimumRentalDays?: number | null;
  onRangeChange?: (range: BookingRangeSummary | null) => void;
}

const NO_DATES: Date[] = [];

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
  priceInsightLink,
  carId,
  carSelf,
  carName,
  dailyPrice,
  priceFrom,
  blockReason,
  similarHref,
  minimumRentalDays,
  onRangeChange,
}: DetailReservationFormProps) {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const maxBillableDays = useClientConfig().maxBillableDays;
  const segmentsQuery = useCarBookableSegments(bookableSegmentsLink);
  const insightQuery = useCarPriceInsight(priceInsightLink);
  const stickyRef = useStickyFit<HTMLDivElement>();

  const fromParam = searchParams.get('from') ?? undefined;
  const untilParam = searchParams.get('until') ?? undefined;
  const segments = useMemo(() => toBookableSegments(segmentsQuery.data), [segmentsQuery.data]);

  const urlDates = useMemo(
    () => parseInitialDates(fromParam, untilParam),
    [fromParam, untilParam],
  );
  // The URL may carry days the car no longer offers: the search filters by day, the segments also by hour.
  const urlDatesBookable = useMemo(() => areBookableDates(urlDates, segments), [urlDates, segments]);
  const [picked, setPicked] = useState<{ over: Date[]; dates: Date[] } | null>(null);
  // The picked days win over the ones of the URL while the car offers them; the calendar and the panel read the same.
  const selectedDates = useMemo(() => {
    if (picked?.over === urlDates && areBookableDates(picked.dates, segments)) return picked.dates;
    return urlDatesBookable ? urlDates : NO_DATES;
  }, [picked, urlDates, urlDatesBookable, segments]);
  const projection = useMemo(() => applyRangeProjection(selectedDates, segments), [selectedDates, segments]);
  const [showDateAlert, setShowDateAlert] = useState(false);

  const onCalendarChange = useCallback(
    (dates: Date[]) => {
      setPicked({ over: urlDates, dates: [...dates] });
      setShowDateAlert(false);
    },
    [urlDates],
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
  const grouped = useMemo(() => groupTotalByPrice(projection.dayPrices), [projection.dayPrices]);

  const onRangeChangeRef = useRef(onRangeChange);
  onRangeChangeRef.current = onRangeChange;
  useEffect(() => {
    const complete = hasCompleteRange(projection.fromDateTime, projection.untilDateTime) && projection.total != null;
    onRangeChangeRef.current?.(
      complete
        ? {
            fromDateTime: projection.fromDateTime,
            untilDateTime: projection.untilDateTime,
            days: projection.billableDays,
            total: projection.total!,
          }
        : null,
    );
  }, [projection]);

  const minRentalDaysAlert =
    minViolated && minimumRentalDays != null && minimumRentalDays > 1
      ? t('validation.reservationForm.minRentalDays', { count: minimumRentalDays })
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
    <div className="detail-reservation-sticky" ref={stickyRef}>
      <DetailReservationPanel
        carId={carId}
        carName={carName}
        dailyPrice={dailyPrice}
        priceFrom={priceFrom}
        marketInsight={insightQuery.data}
        maxBillableDays={maxBillableDays}
        minimumRentalDays={minimumRentalDays}
        blockReason={blockReason}
        onRetry={() => void segmentsQuery.refetch()}
        similarHref={similarHref}
        calendarSlot={
          segmentsQuery.isLoading ? (
            <LoadingBlock variant="inline" />
          ) : (
            <DetailReservationInlineCalendar
              key={`${fromParam}|${untilParam}`}
              segments={segments}
              selectedDates={selectedDates}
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
        priceGroups={grouped.groups}
        totalAmount={projection.total}
        showPricingSummary={projection.showPricing}
        showDateAlert={showDateAlert}
        showUnavailableDatesAlert={
          urlDates.length > 0 && !urlDatesBookable && segments.length > 0 && !projection.fromDateTime
        }
        showMaxBillableAlert={maxViolated}
        minRentalDaysAlert={minRentalDaysAlert}
        submitDisabled={submitDisabled}
        onSubmit={onSubmit}
      />
    </div>
  );
}
