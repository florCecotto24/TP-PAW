import { useLayoutEffect } from 'react';
import { useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';

/** First match wins: a specific route goes before the prefix that also matches it. */
const ROUTE_TITLES: Array<{ test: RegExp; key: string }> = [
  { test: /^\/$/, key: 'title.home' },
  { test: /^\/search/, key: 'title.search' },
  { test: /^\/cars\/[^/]+\/reservation\/new/, key: 'title.newReservation' },
  { test: /^\/cars\//, key: 'title.carDetail' },
  { test: /^\/login/, key: 'title.login' },
  { test: /^\/register/, key: 'title.register' },
  { test: /^\/verify-email/, key: 'title.verifyEmail' },
  { test: /^\/forgot-password/, key: 'title.forgot' },
  { test: /^\/publish-car/, key: 'title.publish' },
  { test: /^\/my-cars\/reservations/, key: 'title.ownerReservations' },
  { test: /^\/my-cars\/car\//, key: 'title.myCarDetail' },
  { test: /^\/my-cars/, key: 'title.myCars' },
  { test: /^\/my-reservations\/[^/]+\/confirmation/, key: 'title.reservationConfirmation' },
  { test: /^\/my-reservations\/[^/]+/, key: 'title.reservationDetail' },
  { test: /^\/my-reservations/, key: 'title.myReservations' },
  { test: /^\/profile/, key: 'title.profile' },
  { test: /^\/my-favorites/, key: 'title.favorites' },
  { test: /^\/users\//, key: 'title.publicProfile' },
  { test: /^\/admin\/users\/create/, key: 'title.adminCreateUser' },
  { test: /^\/admin\/users/, key: 'title.adminUsers' },
  { test: /^\/admin\/catalog/, key: 'title.adminCatalog' },
  { test: /^\/admin\/cars/, key: 'title.adminCars' },
  { test: /^\/admin\/reservations\/[^/]+\/chat/, key: 'title.adminReservationChat' },
  { test: /^\/admin\/reservations/, key: 'title.adminReservations' },
  { test: /^\/admin/, key: 'title.admin' },
];

/**
 * Sets the tab title from the route. A layout effect, so a page rendered below it (the route
 * error page) can still set its own title from a regular effect in the same commit.
 */
export function useDocumentTitle(): void {
  const { pathname } = useLocation();
  const { t, i18n } = useTranslation();

  useLayoutEffect(() => {
    const match = ROUTE_TITLES.find((r) => r.test.test(pathname));
    const brand = t('app.name');
    const page = t(match ? match.key : 'title.notFound');
    document.title = `${page} · ${brand}`;
  }, [pathname, t, i18n.language]);
}
