import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, NavLink, useLocation, useNavigate } from 'react-router-dom';
import { Navbar, Nav, Dropdown, Offcanvas } from 'react-bootstrap';
import i18n, { SUPPORTED_LOCALES, type Locale } from '../i18n';
import { persistLocaleToServer, useSessionStore } from '../session/sessionStore';
import { paths } from '../routes/paths';
import {
  isMyCarsNavActive,
  isOwnerReservationsNavActive,
  isRiderReservationsNavActive,
} from '../routes/navActive';
import { resolveProfilePictureAssetUrl } from '../api/uri';
import { LogoutConfirmModal, Avatar } from './ryden';
import logoUrl from '../assets/images/Ryden_logo.ico';

/** On these the login link keeps no return path: it would point back at an auth screen. */
const AUTH_PATHS = [paths.login, paths.register, paths.verifyEmail, paths.forgotPassword];

const MENU_ID = 'ryden-nav-menu';

export default function NavBar() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const location = useLocation();
  const status = useSessionStore((s) => s.status);
  const currentUser = useSessionStore((s) => s.currentUser);
  const currentUserUri = useSessionStore((s) => s.currentUserUri);
  const logout = useSessionStore((s) => s.logout);
  const [logoutOpen, setLogoutOpen] = useState(false);

  // The menu remembers the route it was opened on, so navigating anywhere closes it.
  const routeKey = location.pathname + location.search;
  const [menuOpenedAt, setMenuOpenedAt] = useState<string | null>(null);
  const menuExpanded = menuOpenedAt === routeKey;
  const closeMenu = () => setMenuOpenedAt(null);

  const isAuthenticated = status === 'authenticated';
  const isAdmin = currentUser?.role === 'admin';
  const lang = i18n.language;

  function onLogoutConfirm() {
    logout();
    setLogoutOpen(false);
    navigate(paths.home);
  }

  function setLanguage(next: Locale) {
    if (next === lang) {
      return;
    }
    void i18n.changeLanguage(next);
    void persistLocaleToServer(next);
  }

  const avatarUrl = currentUser?.hasProfilePicture === false
    ? null
    : resolveProfilePictureAssetUrl(currentUser?.links, currentUserUri);

  const onAuthPage = AUTH_PATHS.some((p) => location.pathname.startsWith(p));
  const loginState = onAuthPage ? undefined : { from: location.pathname + location.search };
  const riderReservationsActive = isRiderReservationsNavActive(location.pathname, location.search);
  const myCarsActive = isMyCarsNavActive(location.pathname, location.search);
  const ownerReservationsActive = isOwnerReservationsNavActive(location.pathname, location.search);

  return (
    <>
      <div className="ryden-header">
        <Navbar
          expand="lg"
          expanded={menuExpanded}
          onToggle={(next) => setMenuOpenedAt(next ? routeKey : null)}
          className="ryden-navbar ry-glass"
        >
          <Navbar.Brand as={Link} to={paths.home} className="ryden-navbar__brand">
            <span className="ryden-navbar__logo">
              <img src={logoUrl} alt="" width={32} height={32} />
            </span>
            {t('app.name')}
          </Navbar.Brand>

          <Navbar.Offcanvas
            id={MENU_ID}
            placement="end"
            aria-labelledby={`${MENU_ID}-title`}
            className="ryden-navbar__menu"
          >
            <Offcanvas.Header closeButton closeLabel={t('common.close')}>
              <Offcanvas.Title id={`${MENU_ID}-title`}>
                {t('nav.menu')}
              </Offcanvas.Title>
            </Offcanvas.Header>
            <Offcanvas.Body className="ryden-navbar__body">
              <Nav as="nav" className="ryden-navbar__links" aria-label={t('nav.mainAria')}>
                <Nav.Link as={NavLink} to={paths.home} end onClick={closeMenu}>
                  {t('nav.home')}
                </Nav.Link>
                <Nav.Link as={NavLink} to={paths.search} onClick={closeMenu}>
                  {t('nav.search')}
                </Nav.Link>
                <Nav.Link as={NavLink} to={paths.publishCar} onClick={closeMenu}>
                  {t('nav.publish')}
                </Nav.Link>
                {isAuthenticated && (
                  <NavLink
                    to={paths.myReservations}
                    className={`nav-link${riderReservationsActive ? ' active' : ''}`}
                    aria-current={riderReservationsActive ? 'page' : undefined}
                    onClick={closeMenu}
                  >
                    {t('nav.myReservations')}
                  </NavLink>
                )}
              </Nav>

              <div className="d-flex flex-wrap align-items-center gap-2 mt-4 mt-lg-0">
                <div className="ryden-language-toggle" role="group" aria-label={t('nav.language')}>
                  {SUPPORTED_LOCALES.map((l) => (
                    <button
                      key={l}
                      type="button"
                      className={`ryden-language-toggle__btn${lang === l ? ' is-active' : ''}`}
                      aria-pressed={lang === l}
                      onClick={() => setLanguage(l)}
                    >
                      {l.toUpperCase()}
                    </button>
                  ))}
                </div>

                {!isAuthenticated && (
                  <>
                    <Link
                      to={paths.login}
                      state={loginState}
                      className="btn btn-light d-inline-flex align-items-center ryden-navbar__auth-btn"
                      onClick={closeMenu}
                    >
                      {t('nav.login')}
                    </Link>
                    <Link
                      to={paths.register}
                      className="btn btn-primary d-inline-flex align-items-center ryden-navbar__auth-btn"
                      onClick={closeMenu}
                    >
                      {t('nav.register')}
                    </Link>
                  </>
                )}
              </div>
            </Offcanvas.Body>
          </Navbar.Offcanvas>

          <div className="d-flex align-items-center gap-2 ms-auto ms-lg-0">
            {isAuthenticated && (
              <Dropdown align="end">
                <Dropdown.Toggle
                  id="navbar-user-menu"
                  variant="light"
                  className="ryden-account__toggle d-flex align-items-center gap-2"
                  aria-label={t('nav.accountMenu')}
                >
                  <Avatar
                    src={avatarUrl}
                    forename={currentUser?.forename}
                    surname={currentUser?.surname}
                    alt=""
                    className="ryden-account__avatar"
                    imgClassName="ryden-account__avatar-img"
                    placeholderClassName="ryden-account__initials"
                  />
                  {currentUser?.forename && (
                    <span className="d-none d-md-inline">{currentUser.forename}</span>
                  )}
                </Dropdown.Toggle>
                <Dropdown.Menu>
                  {isAdmin && (
                    <>
                      <Dropdown.Item as={Link} to={paths.admin.panel}>
                        {t('nav.admin')}
                      </Dropdown.Item>
                      <Dropdown.Divider />
                    </>
                  )}
                  <Dropdown.Item as={Link} to={paths.profile}>
                    {t('nav.profile')}
                  </Dropdown.Item>
                  <Dropdown.Divider />
                  <Dropdown.Item as={Link} to={paths.myCars} active={myCarsActive}>
                    {t('nav.myCars')}
                  </Dropdown.Item>
                  <Dropdown.Item
                    as={Link}
                    to={paths.ownerReservations}
                    active={ownerReservationsActive}
                  >
                    {t('nav.ownerReservations')}
                  </Dropdown.Item>
                  <Dropdown.Item as={Link} to={paths.myFavorites}>
                    {t('nav.favorites')}
                  </Dropdown.Item>
                  <Dropdown.Divider />
                  <Dropdown.Item className="text-danger" onClick={() => setLogoutOpen(true)}>
                    {t('nav.logout')}
                  </Dropdown.Item>
                </Dropdown.Menu>
              </Dropdown>
            )}

            <Navbar.Toggle
              aria-controls={MENU_ID}
              label={t('nav.openMenu')}
              className="btn btn-light ryden-navbar__toggler"
            >
              <i className="bi bi-list" aria-hidden="true" />
            </Navbar.Toggle>
          </div>
        </Navbar>
      </div>

      <LogoutConfirmModal
        open={logoutOpen}
        onClose={() => setLogoutOpen(false)}
        onConfirm={onLogoutConfirm}
      />
    </>
  );
}
