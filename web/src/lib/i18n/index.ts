import { createI18n } from 'vue-i18n'
import { useStorage } from '@vueuse/core'
import { watch, type Ref } from 'vue'
import enUS from './en-US.json'
import type { Translate } from './translate.types'

export type { Translate }

type TranslationsSchema = typeof enUS
export type Locale = 'en-US' | 'es-ES'
export const LOCALES: Locale[] = ['en-US', 'es-ES']

// Get browser default locale
const getBrowserLocale = (): Locale => {
  const browserLang = navigator.language
  if (browserLang.startsWith('es')) {
    return 'es-ES'
  }
  return 'en-US'
}

// Create reactive storage for locale
export const storedLocale = useStorage<Locale>('locale', getBrowserLocale())

export const i18n = createI18n({
  legacy: false,
  locale: storedLocale.value,
  fallbackLocale: 'en-US',
  messages: { 'en-US': enUS } as Partial<Record<Locale, TranslationsSchema>>,
})

const localeLoaders: Record<Exclude<Locale, 'en-US'>, () => Promise<{ default: unknown }>> = {
  'es-ES': () => import('./es-ES.json'),
}

async function loadLocaleMessages(locale: Locale) {
  if (locale === 'en-US' || i18n.global.availableLocales.includes(locale)) return
  const { default: messages } = await localeLoaders[locale]()
  i18n.global.setLocaleMessage(locale, messages as TranslationsSchema)
}

// The typed `i18n.global.t` overloads exceed TS's instantiation depth at most call sites.
export const translate = (i18n.global as unknown as { t: Translate }).t

export const localeReady = loadLocaleMessages(storedLocale.value)

// Sync i18n locale with stored locale (locale is a Ref in composition API)
const localeRef = i18n.global.locale as unknown as Ref<Locale>
watch(storedLocale, async (newLocale) => {
  await loadLocaleMessages(newLocale)
  localeRef.value = newLocale
})

watch(() => localeRef.value, (newLocale) => {
  if (storedLocale.value !== newLocale) {
    storedLocale.value = newLocale
  }
})
