import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import LanguageDetector from 'i18next-browser-languagedetector'

import en from './locales/en.json'
import he from './locales/he.json'

export const defaultNS = 'translation'
export const resources = {
  en: { translation: en },
  he: { translation: he },
} as const

// Read the saved choice BEFORE init: init with lng:'en' re-caches 'en' and would overwrite it.
export const savedLanguage: string | null =
  typeof window !== 'undefined' ? window.localStorage.getItem('i18nextLng') : null

i18n
  .use(LanguageDetector)
  .use(initReactI18next)
  .init({
    resources,
    defaultNS,
    // Always render 'en' first so server HTML and the first client render match (no hydration error);
    // Providers switches to the saved/browser language right after mount. The detector still caches choices.
    lng: 'en',
    fallbackLng: 'en',
    supportedLngs: ['en', 'he'],
    interpolation: {
      escapeValue: false,
    },
    detection: {
      order: ['localStorage', 'navigator'],
      caches: ['localStorage'],
    },
  })

export default i18n
