/**
 * Gives link-preview crawlers a card for shared places, directions, routes, canvases and collections. People get the
 * app shell untouched; the card comes from the API's `GET /link-preview`.
 */
import type { Context } from '@netlify/edge-functions'

import { isPreviewCrawler, withPreviewMeta } from '../../src/lib/links/link-preview-page.ts'

const API_ORIGIN = Netlify.env.get('VITE_SERVER_ORIGIN') || 'https://api.parchment.app'
const TIMEOUT_MS = 2500

export default async (request: Request, context: Context) => {
  const response = await context.next()
  if (!isPreviewCrawler(request.headers.get('user-agent'))) return response
  if (!response.headers.get('content-type')?.includes('text/html')) return response
  try {
    const card = await fetch(`${API_ORIGIN}/link-preview?url=${encodeURIComponent(request.url)}`, {
      headers: { 'accept-language': request.headers.get('accept-language') ?? 'en-US' },
      signal: AbortSignal.timeout(TIMEOUT_MS),
    })
    if (!card.ok) return response
    const { meta } = (await card.json()) as { meta: string }
    const headers = new Headers(response.headers)
    headers.delete('content-length')
    return new Response(withPreviewMeta(await response.text(), meta), { status: response.status, headers })
  } catch {
    return response
  }
}
