import { useEffect, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { formatCurrency } from '../../../../api/format';
import { formatWallDay } from '../../../../i18n/dateFormat';
import type { BookingRangeSummary } from '../DetailReservationForm';

export interface MobileBookingBarProps {
  dailyPrice: number | null;
  priceFrom: boolean;
  range: BookingRangeSummary | null;
}

/** Whether the booking panel is on screen: the bar steps aside so it never covers the panel's CTA. */
function usePanelInView(): boolean {
  const [inView, setInView] = useState(false);
  useEffect(() => {
    const panel = document.getElementById('reservar');
    if (!panel || typeof IntersectionObserver === 'undefined') return undefined;
    const observer = new IntersectionObserver(([entry]) => setInView(entry.isIntersecting));
    observer.observe(panel);
    return () => observer.disconnect();
  }, []);
  return inView;
}

/** Phones only: the booking summary pinned to the bottom of the page, with a jump to {@code #reservar}. */
export default function MobileBookingBar({ dailyPrice, priceFrom, range }: MobileBookingBarProps) {
  const { t, i18n } = useTranslation();
  const panelInView = usePanelInView();

  let main: ReactNode = null;
  let sub: string | null = null;
  if (range) {
    main = (
      <>
        {formatCurrency(range.total)} <span className="ry-booking-bar__unit">{t('browse.detail.mobileBar.total')}</span>
      </>
    );
    sub = t('browse.detail.mobileBar.range', {
      from: formatWallDay(range.fromDateTime, 'short', i18n.language),
      until: formatWallDay(range.untilDateTime, 'short', i18n.language),
      count: range.days,
    });
  } else if (dailyPrice != null) {
    main = (
      <>
        {priceFrom ? <span className="ry-booking-bar__unit">{t('browse.detail.priceFrom')} </span> : null}
        {formatCurrency(dailyPrice)} <span className="ry-booking-bar__unit">/ {t('browse.detail.perDay')}</span>
      </>
    );
  }

  return (
    <section
      className="ry-booking-bar ry-glass"
      aria-label={t('browse.detail.mobileBar.aria')}
      data-panel-in-view={panelInView ? 'true' : undefined}
    >
      <span className="ry-booking-bar__text">
        {main ? <span className="ry-booking-bar__main">{main}</span> : null}
        {sub ? <span className="ry-booking-bar__sub">{sub}</span> : null}
      </span>
      <a className="btn btn-primary ry-booking-bar__cta" href={range ? '#detail_pricing_summary' : '#reservar'}>
        {range ? t('browse.detail.reserve') : t('browse.detail.mobileBar.chooseDates')}
      </a>
    </section>
  );
}
