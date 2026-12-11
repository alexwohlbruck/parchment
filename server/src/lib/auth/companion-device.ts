export const COMPANION_PLATFORMS = ['watchos', 'wearos'] as const
export type CompanionPlatform = (typeof COMPANION_PLATFORMS)[number]

export interface CompanionDevice {
  platform: CompanionPlatform
  model: string
}

const OS_NAMES: Record<CompanionPlatform, string> = { watchos: 'watchOS', wearos: 'Wear OS' }

const COMPANION_AGENT = /^Parchment(?:\/\S+)? \((watchOS|Wear OS); (.+)\)$/

/** The user agent a watch's session is stored with, e.g. `Parchment/1.4.0 (watchOS; Watch7,5)`. */
export function companionUserAgent({
  platform,
  model,
  appVersion,
}: CompanionDevice & { appVersion?: string }): string {
  const product = appVersion ? `Parchment/${appVersion}` : 'Parchment'
  return `${product} (${OS_NAMES[platform]}; ${model})`
}

/** Reads back what `companionUserAgent` wrote; null for any other agent. */
export function companionDevice(userAgent: string | null | undefined): CompanionDevice | null {
  const match = userAgent?.match(COMPANION_AGENT)
  if (!match) return null
  const platform = match[1] === 'watchOS' ? 'watchos' : 'wearos'
  return { platform, model: match[2] }
}
