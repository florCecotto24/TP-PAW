import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import es from './locales/es.json';
import en from './locales/en.json';
import { setAcceptLanguageProvider } from '../api/client';
import { authI18n } from '../features/auth';
import { browseI18n } from '../features/browse';
import { ownerI18n } from '../features/owner';
import { reservationsI18n } from '../features/reservations';
import { profileI18n } from '../features/profile';
import { adminI18n } from '../features/admin';
import { rydenI18n } from '../components/ryden/i18n';

// Texts of the SPA: Spanish by default, English as the fallback. A signed-in user also keeps the choice in `latestLocale`.

export const SUPPORTED_LOCALES = ['es', 'en'] as const;
export type Locale = (typeof SUPPORTED_LOCALES)[number];

const LOCALE_STORAGE_KEY = 'ryden.locale';

export function isSupported(value: string): value is Locale {
  return (SUPPORTED_LOCALES as readonly string[]).includes(value);
}

/** First language: the one chosen before (localStorage), then the one of the browser, then Spanish. */
function detectInitialLocale(): Locale {
  try {
    const saved = localStorage.getItem(LOCALE_STORAGE_KEY);
    if (saved && isSupported(saved)) {
      return saved;
    }
  } catch {
    /* no localStorage: go on without it */
  }
  const navLang = typeof navigator !== 'undefined' ? (navigator.language ?? '') : '';
  const prefix = navLang.slice(0, 2).toLowerCase();
  return isSupported(prefix) ? prefix : 'es';
}

type Tree = { [key: string]: string | Tree };

/** Nests the flat keys ("auth.login.title") that some features use, so `t('a.b.c')` finds every text. */
function unflatten(source: Record<string, unknown>): Tree {
  const out: Tree = {};
  for (const [key, value] of Object.entries(source)) {
    const nestedValue: string | Tree =
      value !== null && typeof value === 'object'
        ? unflatten(value as Record<string, unknown>)
        : String(value);
    const parts = key.split('.');
    let node = out;
    for (let i = 0; i < parts.length - 1; i++) {
      const part = parts[i];
      const existing = node[part];
      if (existing === undefined) {
        node[part] = {};
      } else if (typeof existing === 'string') {
        node[part] = { label: existing };
      } else if (existing === null || typeof existing !== 'object') {
        node[part] = {};
      }
      node = node[part] as Tree;
    }
    const leaf = parts[parts.length - 1];
    const existing = node[leaf];
    if (typeof nestedValue === 'object') {
      if (typeof existing === 'object' && existing !== null) {
        node[leaf] = deepMerge(existing, nestedValue);
      } else if (typeof existing === 'string') {
        node[leaf] = deepMerge({ label: existing }, nestedValue);
      } else {
        node[leaf] = nestedValue;
      }
    } else if (typeof existing === 'object' && existing !== null) {
      (existing as Tree).label = nestedValue;
    } else {
      node[leaf] = nestedValue;
    }
  }
  return out;
}

function deepMerge(a: Tree, b: Tree): Tree {
  const out: Tree = { ...a };
  for (const [key, value] of Object.entries(b)) {
    const existing = out[key];
    if (typeof existing === 'object' && existing !== null && typeof value === 'object') {
      out[key] = deepMerge(existing, value as Tree);
    } else {
      out[key] = value;
    }
  }
  return out;
}

function bundle(...parts: Array<Record<string, unknown>>): Tree {
  return parts.map(unflatten).reduce(deepMerge, {} as Tree);
}

const esBundle = bundle(
  es,
  rydenI18n.es,
  authI18n.es,
  browseI18n.es,
  ownerI18n.es,
  reservationsI18n.es,
  profileI18n.es,
  adminI18n.es,
);
const enBundle = bundle(
  en,
  rydenI18n.en,
  authI18n.en,
  browseI18n.en,
  ownerI18n.en,
  reservationsI18n.en,
  profileI18n.en,
  adminI18n.en,
);

const initialLocale = detectInitialLocale();

void i18n.use(initReactI18next).init({
  resources: {
    es: { translation: esBundle },
    en: { translation: enBundle },
  },
  lng: initialLocale,
  fallbackLng: 'en',
  interpolation: { escapeValue: false }, // React already escapes
  returnNull: false,
});

function syncDocumentLang(lng: string): void {
  const base = lng.split('-')[0];
  if (base) {
    document.documentElement.lang = base;
  }
}

// The HTML starts with a fixed `lang`; this one is the language in use.
syncDocumentLang(initialLocale);

// Every request sends the active language in `Accept-Language`, and the client does not depend on i18next.
setAcceptLanguageProvider(() => i18n.language || null);

// Keeps the choice for the next visit and updates `<html lang>`.
i18n.on('languageChanged', (lng) => {
  syncDocumentLang(lng);
  try {
    localStorage.setItem(LOCALE_STORAGE_KEY, lng);
  } catch {
    /* no localStorage: go on without it */
  }
});

export default i18n;
