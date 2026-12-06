import UAParser from 'ua-parser-js'

const NATIVE_APP = /^Parchment\/\S+ \((iOS|Android)\b/

export type SessionDevice = { os?: string; browser?: string }

export function sessionDevice(userAgent: string | null | undefined): SessionDevice {
  if (!userAgent) return {}
  const app = userAgent.match(NATIVE_APP)
  if (app) return { os: app[1], browser: 'Parchment' }
  const parsed = new UAParser(userAgent)
  return { os: parsed.getOS().name, browser: parsed.getBrowser().name }
}

export function sessionDeviceLabel({ os, browser }: SessionDevice): string {
  return [os, browser].filter(Boolean).join(' · ')
}
