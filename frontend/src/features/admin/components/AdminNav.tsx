import { useLayoutEffect, useRef, type FocusEvent } from 'react';
import { NavLink, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { paths } from '../../../routes/paths';

const linkClass = ({ isActive }: { isActive: boolean }) =>
  `nav-link${isActive ? ' active fw-semibold' : ''}`;

const FOCUS_RING_ROOM_PX = 5;

/** Scrolls only the band, sideways: scrollIntoView could also move the page. */
function bringIntoView(band: HTMLElement, pill: Element) {
  const bandBox = band.getBoundingClientRect();
  const pillBox = pill.getBoundingClientRect();
  const hiddenLeft = bandBox.left + FOCUS_RING_ROOM_PX - pillBox.left;
  const hiddenRight = pillBox.right + FOCUS_RING_ROOM_PX - bandBox.right;
  if (hiddenLeft > 0) band.scrollLeft -= hiddenLeft;
  else if (hiddenRight > 0) band.scrollLeft += hiddenRight;
}

export default function AdminNav() {
  const { t, i18n } = useTranslation();
  const { pathname } = useLocation();
  const bandRef = useRef<HTMLUListElement>(null);

  useLayoutEffect(() => {
    let current = true;
    const showActivePill = () => {
      const band = bandRef.current;
      const active = band?.querySelector('[aria-current="page"]');
      if (current && band && active) bringIntoView(band, active);
    };
    showActivePill();
    // The web font changes the pills' widths when it arrives.
    void document.fonts?.ready.then(showActivePill);
    return () => {
      current = false;
    };
  }, [pathname, i18n.language]);

  const onFocus = (event: FocusEvent<HTMLUListElement>) => {
    // Only for the keyboard: moving the band under a mouse press could lose the click.
    if (event.target.matches(':focus-visible')) bringIntoView(event.currentTarget, event.target);
  };

  return (
    <ul ref={bandRef} className="nav nav-pills flex-wrap gap-1 mb-4" onFocus={onFocus}>
      <li className="nav-item">
        <NavLink to={paths.admin.panel} end className={linkClass}>
          {t('admin.nav.panel')}
        </NavLink>
      </li>
      <li className="nav-item">
        <NavLink to={paths.admin.users} className={linkClass}>
          {t('admin.nav.users')}
        </NavLink>
      </li>
      <li className="nav-item">
        <NavLink to={paths.admin.catalog} className={linkClass}>
          {t('admin.nav.catalog')}
        </NavLink>
      </li>
      <li className="nav-item">
        <NavLink to={paths.admin.cars} className={linkClass}>
          {t('admin.nav.cars')}
        </NavLink>
      </li>
      <li className="nav-item">
        <NavLink to={paths.admin.reservations} className={linkClass}>
          {t('admin.nav.reservations')}
        </NavLink>
      </li>
    </ul>
  );
}
