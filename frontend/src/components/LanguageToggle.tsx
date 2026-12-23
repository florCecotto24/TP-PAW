import { useTranslation } from 'react-i18next';
import i18n, { SUPPORTED_LOCALES, type Locale } from '../i18n';
import { persistLocaleToServer } from '../session/sessionStore';

/** ES / EN switch of the header, also alone on the screens without one. */
export default function LanguageToggle() {
  const { t } = useTranslation();
  const lang = i18n.language;

  function setLanguage(next: Locale) {
    if (next === lang) {
      return;
    }
    void i18n.changeLanguage(next);
    void persistLocaleToServer(next);
  }

  return (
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
  );
}
