import { Suspense, useEffect } from 'react';
import { matchPath, Outlet, useLocation } from 'react-router-dom';
import NavBar from './NavBar';
import Footer from './Footer';
import LanguageToggle from './LanguageToggle';
import { BlockedUserBanner, LoadingBlock } from './ryden';
import { useDocumentTitle } from '../i18n/useDocumentTitle';
import { paths } from '../routes/paths';
import { useSessionStore } from '../session/sessionStore';

/** Their own logo leads home, so of the header they only keep the language switch. */
const PATHS_WITHOUT_HEADER = [paths.login, paths.register];

/** Root layout: sticky header, optional blocked-user banner, the page's only <main>, footer. */
export default function Layout() {
  useDocumentTitle();
  const { pathname, hash } = useLocation();
  const currentUser = useSessionStore((s) => s.currentUser);
  const withHeader = !PATHS_WITHOUT_HEADER.some((path) => matchPath(path, pathname) !== null);
  const showBlockedBanner = currentUser?.blocked === true;

  useEffect(() => {
    if (!hash && typeof window.scrollTo === 'function') {
      window.scrollTo({ top: 0, left: 0, behavior: 'instant' });
    }
  }, [pathname, hash]);

  return (
    <div className="min-vh-100">
      {withHeader ? (
        <NavBar />
      ) : (
        <div className="auth-page__language">
          <LanguageToggle />
        </div>
      )}
      {showBlockedBanner ? (
        <BlockedUserBanner
          blockReason={currentUser?.blockReason}
          blockedOverdueReservationUri={currentUser?.links?.['blocked-overdue-reservation']}
          overdueRefundProofCount={currentUser?.overdueRefundProofCount}
        />
      ) : null}
      <main>
        {/* Covers the lazy pages: every one but Home. */}
        <Suspense fallback={<LoadingBlock variant="page" className="py-5" />}>
          <Outlet />
        </Suspense>
      </main>
      {withHeader ? <Footer /> : null}
    </div>
  );
}
