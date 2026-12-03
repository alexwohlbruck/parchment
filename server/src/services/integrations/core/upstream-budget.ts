/**
 * Daily call caps on paid upstream APIs, so abuse that slips past the request
 * limits runs into a ceiling instead of a bill. Counts are in memory and reset
 * at UTC midnight. Override with UPSTREAM_DAILY_CAPS="google-maps=5000,serpapi=0"
 * (0 removes the cap).
 */

import { IntegrationId } from '../../../types/integration.enums'
import { logger } from '../../../lib/logger'

export const GOOGLE_3D_TILES = 'google-3d-tiles'

const DEFAULT_CAPS: Record<string, number> = {
  [IntegrationId.GOOGLE_MAPS]: 20_000,
  [IntegrationId.FOURSQUARE]: 20_000,
  [IntegrationId.GEOAPIFY]: 3_000,
  [IntegrationId.TRANSITLAND]: 20_000,
  [IntegrationId.LITEAPI]: 20_000,
  [IntegrationId.SERPAPI]: 500,
  [IntegrationId.OPENWEATHERMAP]: 1_000,
  [IntegrationId.MAPILLARY]: 200_000,
  [IntegrationId.ESRI]: 60_000,
  [GOOGLE_3D_TILES]: 50_000,
}

export class UpstreamBudgetExceeded extends Error {
  constructor(readonly service: string) {
    super(`Daily ${service} budget spent`)
    this.name = 'UpstreamBudgetExceeded'
  }
}

export function parseCaps(spec: string | undefined): Record<string, number> {
  const caps: Record<string, number> = {}
  for (const entry of (spec ?? '').split(',')) {
    const [name, value] = entry.split('=').map((part) => part.trim())
    const cap = Number(value)
    if (name && value && Number.isInteger(cap) && cap >= 0) caps[name] = cap
  }
  return caps
}

const dayOf = (now: number) => Math.floor(now / 86_400_000)

export class UpstreamBudget {
  private day = -1
  private spent = new Map<string, number>()

  constructor(private readonly caps: Record<string, number>) {}

  /** Records one call; false once `service` has spent today's cap. */
  take(service: string, now = Date.now()): boolean {
    const cap = this.caps[service]
    if (!cap) return true
    if (dayOf(now) !== this.day) {
      this.day = dayOf(now)
      this.spent.clear()
    }
    const used = (this.spent.get(service) ?? 0) + 1
    if (used > cap) return false
    this.spent.set(service, used)
    if (used === cap) logger.warn({ service, cap }, 'Upstream daily budget spent')
    return true
  }

  /** Seconds until the caps reset. */
  static resetsIn(now = Date.now()) {
    return Math.max(1, Math.ceil(((dayOf(now) + 1) * 86_400_000 - now) / 1000))
  }
}

const budget = new UpstreamBudget({
  ...DEFAULT_CAPS,
  ...parseCaps(process.env.UPSTREAM_DAILY_CAPS),
})

/** Throws `UpstreamBudgetExceeded` once `service` has spent today's cap. */
export function spendUpstream(service: string) {
  if (!budget.take(service)) throw new UpstreamBudgetExceeded(service)
}

/** `fetch` that counts against `service`'s daily cap. */
export function budgetedFetch(service: string, input: string | URL | Request, init?: RequestInit) {
  spendUpstream(service)
  return fetch(input, init)
}
