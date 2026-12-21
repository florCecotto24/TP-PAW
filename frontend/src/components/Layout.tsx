import { Suspense } from 'react';
import { Outlet } from 'react-router-dom';
import NavBar from './NavBar';
import Footer from './Footer';
import { BlockedUserBanner, LoadingBlock } from './ryden';
import { useDocumentTitle } from '../i18n/useDocumentTitle';
import { useSessionStore } from '../session/sessionStore';

/** Root layout: sticky header, optional blocked-user banner, the page's only <main>, footer. */
export default function Layout() {
  useDocumentTitle();
  const currentUser = useSessionStore((s) => s.currentUser);
  const showBlockedBanner = currentUser?.blocked === true;

  return (
    <div className="min-vh-100">
      <NavBar />
      <div>
        {showBlockedBanner ? (
          <BlockedUserBanner
            blockReason={currentUser?.blockReason}
            blockedOverdueReservationUri={currentUser?.links?.['blocked-overdue-reservation']}
            overdueRefundProofCount={currentUser?.overdueRefundProofCount}
          />
        ) : null}
        <main>
          {/* Suspense boundary: cubre las páginas lazy-loadeadas de browse
              (excepto Home), owner, reservations, profile y admin. */}
          <Suspense fallback={<LoadingBlock variant="page" className="py-5" />}>
            <Outlet />
          </Suspense>
        </main>
        <Footer />
      </div>
    </div>
  );
}
