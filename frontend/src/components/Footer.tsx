import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import i18n from '../i18n';
import { persistLocaleToServer } from '../session/sessionStore';
import { paths } from '../routes/paths';
import logoUrl from '../assets/images/Ryden_logo.ico';

/** Page footer: brand and copyright, then Explore, Publish and the switch to the other language. */
export default function Footer() {
  const { t } = useTranslation();
  const year = new Date().getFullYear();
  const otherLocale = i18n.language === 'en' ? 'es' : 'en';

  function switchLanguage() {
    void i18n.changeLanguage(otherLocale);
    void persistLocaleToServer(otherLocale);
  }

  return (
    <footer className="ryden-footer d-flex flex-wrap align-items-center justify-content-between gap-3">
      <span className="ryden-footer__brand">
        <span className="ryden-footer__logo">
          <img src={logoUrl} alt="" width={26} height={26} />
        </span>
        <span className="ryden-footer__name">{t('app.name')}</span>
        <span>{t('footer.copyright', { year, name: t('app.name') })}</span>
      </span>
      <nav className="ryden-footer__nav d-flex flex-wrap" aria-label={t('footer.navAria')}>
        <Link to={paths.search}>{t('nav.search')}</Link>
        <Link to={paths.publishCar}>{t('nav.publish')}</Link>
        <button type="button" className="ryden-footer__lang" lang={otherLocale} onClick={switchLanguage}>
          {t('footer.switchLanguage')}
        </button>
      </nav>
    </footer>
  );
}
