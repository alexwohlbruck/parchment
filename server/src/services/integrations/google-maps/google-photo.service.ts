import { integrationManager } from '..'
import { budgetedFetch } from '../core/upstream-budget'
import { IntegrationId } from '../../../types/integration.enums'
import { MemoCache } from '../../../lib/memo-cache'
import { logError } from '../../../lib/logger'
import { GOOGLE_MAPS_PHOTO_URL } from './google-maps-constants'

const PHOTO_REF = /^[A-Za-z0-9_-]{1,1024}$/
const PHOTO_MAX_WIDTH = 200

export const isGooglePhotoRef = (ref: string) => PHOTO_REF.test(ref)

export type GooglePhotoResult = { location: string } | 'not-configured' | 'not-found'

/** Google answers a photo request with a redirect to a keyless image URL, which is all we hand out. */
const locations = new MemoCache<GooglePhotoResult>({
  max: 5000,
  ttlMs: 6 * 60 * 60_000,
  keep: (result) => typeof result === 'object',
})

function googleApiKey(): string | undefined {
  return integrationManager
    .getConfiguredIntegrations()
    .find((i) => i.integrationId === IntegrationId.GOOGLE_MAPS)?.config?.apiKey
}

async function fetchPhotoLocation(ref: string): Promise<GooglePhotoResult> {
  const apiKey = googleApiKey()
  if (!apiKey) return 'not-configured'

  const url = new URL(GOOGLE_MAPS_PHOTO_URL)
  url.searchParams.set('maxwidth', String(PHOTO_MAX_WIDTH))
  url.searchParams.set('photo_reference', ref)
  url.searchParams.set('key', apiKey)

  try {
    const response = await budgetedFetch(IntegrationId.GOOGLE_MAPS, url, { redirect: 'manual' })
    const location = response.headers.get('location')
    if (response.status >= 300 && response.status < 400 && location?.startsWith('https://')) {
      return { location }
    }
    logError(`Google photo: unexpected ${response.status}`)
  } catch (error) {
    logError('Google photo lookup failed', error)
  }
  return 'not-found'
}

export function resolveGooglePhoto(ref: string): Promise<GooglePhotoResult> {
  return locations.get(ref, () => fetchPhotoLocation(ref))
}
