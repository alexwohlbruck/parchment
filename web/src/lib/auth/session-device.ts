import UAParser from 'ua-parser-js'
import type { CompanionPlatform, Session } from '@/types/session.types'

const NATIVE_APP = /^Parchment\/\S+ \((iOS|Android)\b/

export const WATCH_NAME_KEYS: Record<CompanionPlatform, string> = {
  watchos: 'watch.sessions.appleWatch',
  wearos: 'watch.sessions.wearOs',
}

export type SessionDevice = { os?: string; browser?: string; watch?: CompanionPlatform; model?: string }

export function sessionDevice({
  userAgent,
  platform,
  model,
}: Pick<Session, 'userAgent'> & Partial<Pick<Session, 'platform' | 'model'>>): SessionDevice {
  if (platform) return { watch: platform, model: model ?? undefined, browser: 'Parchment' }
  if (!userAgent) return {}
  const app = userAgent.match(NATIVE_APP)
  if (app) return { os: app[1], browser: 'Parchment' }
  const parsed = new UAParser(userAgent)
  return { os: parsed.getOS().name, browser: parsed.getBrowser().name }
}

/** `os` is the watch's name for a watch session; the caller translates it from `WATCH_NAME_KEYS`. */
export function sessionDeviceLabel({ os, browser, model }: SessionDevice): string {
  return [os, model ?? browser].filter(Boolean).join(' · ')
}
