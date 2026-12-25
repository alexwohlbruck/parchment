import {
  UpstreamBudget,
  UpstreamBudgetExceeded,
  spendUpstream,
} from '../integrations/core/upstream-budget'

export const badTileRequest = () =>
  new Response('Invalid tile request', { status: 400 })

/**
 * CORS for tile answers: a fixed `*`, not an echo of the caller's origin. A
 * tile's `Vary: Accept-Encoding` displaces `Vary: Origin`, so a shared cache
 * would replay the first site's origin to every other one.
 */
export const PUBLIC_TILE_CORS = { 'Access-Control-Allow-Origin': '*' } as const

/** Null while `service` has budget left today, else the error to answer with. */
export function overBudget(service: string, status = 503): Response | null {
  try {
    spendUpstream(service)
    return null
  } catch (error) {
    if (!(error instanceof UpstreamBudgetExceeded)) throw error
    return new Response('Daily limit reached', {
      status,
      headers: { 'Retry-After': String(UpstreamBudget.resetsIn()) },
    })
  }
}
