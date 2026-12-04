import type { AskAccess } from '../../types/ask.types'
import type { TranslationKey } from '../i18n/i18n.types'

type Denied = Extract<AskAccess, { allowed: false }>

/** The HTTP status and body for a request the model can't run on. */
export function askDenial(access: Denied, t: (key: TranslationKey) => string) {
  switch (access.reason) {
    case 'quota-exceeded':
      return {
        code: 429 as const,
        body: { message: t('errors.ask.quotaExceeded'), reason: access.reason, limit: access.limit, resetsAt: access.resetsAt },
      }
    case 'not-permitted':
      return { code: 403 as const, body: { message: t('errors.ask.notPermitted'), reason: access.reason } }
    case 'turned-off':
      return { code: 403 as const, body: { message: t('errors.ask.turnedOff'), reason: access.reason } }
    default:
      return { code: 501 as const, body: { message: t('errors.ask.notConfigured'), reason: access.reason } }
  }
}
