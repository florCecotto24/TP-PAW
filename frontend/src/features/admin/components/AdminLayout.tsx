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
        {/* Suspense boundary para las sub-páginas lazy del área admin: mantiene el
            shell + nav montados mientras carga el chunk de la sección activa. */}
        <Suspense fallback={<LoadingBlock variant="page" className="py-4" />}>
          <Outlet />
        </Suspense>
      </div>
    </>
  );
}
