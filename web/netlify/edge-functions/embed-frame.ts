/**
 * Let parchment.app frame the embeddable map, and nobody else.
 *
 * Takes the app's own Content-Security-Policy (see netlify.toml) and swaps
 * only its `frame-ancestors`, so the embed keeps every other restriction the
 * app has. Applied to `/embed*` alone; the app itself stays unframeable.
 */
import type { Context } from '@netlify/edge-functions'

const ANCESTORS = "frame-ancestors 'self' https://parchment.app https://www.parchment.app"

export default async (_request: Request, context: Context) => {
  const response = await context.next()
  const csp = response.headers.get('content-security-policy') ?? ''
  // A comma-joined pair of policies comes apart here into duplicate
  // directives; keep the first of each, which is the app's.
  const seen = new Set<string>()
  const kept = csp
    .split(/[;,]/)
    .map((d) => d.trim())
    .filter((d) => {
      const name = d.split(/\s+/)[0]
      if (!d || !name || name === 'frame-ancestors' || seen.has(name)) return false
      seen.add(name)
      return true
    })
  response.headers.set('content-security-policy', [...kept, ANCESTORS].join('; '))
  response.headers.delete('x-frame-options')
  return response
}

// Routed by the [[edge_functions]] entry in netlify.toml, not an inline
// `config` export: declaring it in both places runs it twice.
