// https://openweathermap.org/current#multi
const OPENWEATHERMAP_LANGUAGES = new Set([
  'af', 'al', 'ar', 'az', 'be', 'bg', 'ca', 'cz', 'da', 'de', 'el', 'en', 'es', 'eu', 'fa', 'fi',
  'fr', 'gl', 'he', 'hi', 'hr', 'hu', 'id', 'it', 'ja', 'kr', 'la', 'lt', 'mk', 'nl', 'no', 'pl',
  'pt', 'pt_br', 'ro', 'ru', 'se', 'sk', 'sl', 'sp', 'sq', 'sr', 'sv', 'th', 'tr', 'ua', 'uk',
  'vi', 'zh_cn', 'zh_tw', 'zu',
])

/** The OpenWeatherMap language for a locale such as `pt-BR` or `es`, falling back to English. */
export function openWeatherMapLanguage(locale: string | undefined): string {
  const normalized = (locale ?? '').trim().toLowerCase().replace('-', '_')
  if (OPENWEATHERMAP_LANGUAGES.has(normalized)) return normalized
  const base = normalized.split('_')[0]!
  return OPENWEATHERMAP_LANGUAGES.has(base) ? base : 'en'
}
