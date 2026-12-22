import { useLayoutEffect, useRef, type FocusEvent } from 'react';
import { NavLink, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { paths } from '../../../routes/paths';
import { adminSections } from '../sections';

const linkClass = ({ isActive }: { isActive: boolean }) =>
  `nav-link${isActive ? ' active fw-semibold' : ''}`;

/** The bar's own padding plus its border: the first and last pill bring the bar to its very end. */
const EDGE_ROOM_PX = 11;

/** Scrolls only the band, sideways: scrollIntoView could also move the page. */
function bringIntoView(band: HTMLElement, pill: Element) {
  const bandBox = band.getBoundingClientRect();
  const pillBox = pill.getBoundingClientRect();
  const hiddenLeft = bandBox.left + EDGE_ROOM_PX - pillBox.left;
  const hiddenRight = pillBox.right + EDGE_ROOM_PX - bandBox.right;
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
    <ul ref={bandRef} className="nav nav-pills admin-layout-band" onFocus={onFocus}>
      <li className="nav-item">
        <NavLink to={paths.admin.panel} end className={linkClass}>
          <i className="bi bi-grid" aria-hidden="true" />
          {t('admin.nav.panel')}
        </NavLink>
      </li>
      {adminSections.map((section) => (
        <li key={section.to} className="nav-item">
          <NavLink to={section.to} className={linkClass}>
            <i className={`bi ${section.icon}`} aria-hidden="true" />
            {t(section.navKey)}
          </NavLink>
        </li>
      ))}
    </ul>
  );
}
