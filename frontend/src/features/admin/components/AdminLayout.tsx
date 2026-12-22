import { Suspense } from 'react';
import { Outlet } from 'react-router-dom';
import AdminNav from './AdminNav';
import { LoadingBlock } from '../../../components/ryden';

interface AdminLayoutProps {
  /** The section bar; the panel hides it. */
  showNav?: boolean;
}

export default function AdminLayout({ showNav = true }: AdminLayoutProps) {
  return (
    <>
      {showNav ? (
        <div className="container">
          <AdminNav />
        </div>
      ) : null}
      <div className={`container pb-4${showNav ? '' : ' pt-5'}`}>
        {/* Keeps the shell and the nav mounted while the chunk of a section loads. */}
        <Suspense fallback={<LoadingBlock variant="page" className="py-4" />}>
          <Outlet />
        </Suspense>
      </div>
    </>
  );
}
