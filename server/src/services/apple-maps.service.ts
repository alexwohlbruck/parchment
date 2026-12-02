import { API_CONFIG } from '../config/api.config'
import { budgetedFetch } from '../lib/upstream-budget'
import { logError } from '../lib/logger'

const { TEAM_ID, KEY_ID, PRIVATE_KEY, BASE_URL } = API_CONFIG.APPLE_MAPS
const SERVICE = 'apple-maps'
/** Apple caps auth tokens at a week; an hour is plenty to mint access tokens from. */
const AUTH_TOKEN_TTL_S = 60 * 60

export interface ApplePlace {
  id: string
  name: string
  lat: number
  lng: number
  address: string | null
}

interface AppleApiPlace {
  id: string
  name: string
  coordinate: { latitude: number; longitude: number }
  formattedAddressLines?: string[]
}

let accessToken: { value: string; expiresAt: number } | null = null

export function isAppleMapsConfigured(): boolean {
  return Boolean(TEAM_ID && KEY_ID && PRIVATE_KEY)
}

function base64url(bytes: ArrayBuffer | Uint8Array | string): string {
  return Buffer.from(typeof bytes === 'string' ? bytes : new Uint8Array(bytes)).toString('base64url')
}

/** An ES256 JWT signed with the MapKit key, which Apple trades for a short-lived access token. */
async function authToken(): Promise<string> {
  const pem = PRIVATE_KEY!.replace(/-----[^-]+-----/g, '').replace(/\s/g, '')
  const key = await crypto.subtle.importKey(
    'pkcs8',
    Buffer.from(pem, 'base64'),
    { name: 'ECDSA', namedCurve: 'P-256' },
    false,
    ['sign'],
  )
  const now = Math.floor(Date.now() / 1000)
  const unsigned = [
    base64url(JSON.stringify({ alg: 'ES256', kid: KEY_ID, typ: 'JWT' })),
    base64url(JSON.stringify({ iss: TEAM_ID, iat: now, exp: now + AUTH_TOKEN_TTL_S })),
  ].join('.')
  const signature = await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, key, Buffer.from(unsigned))
  return `${unsigned}.${base64url(signature)}`
}

async function currentAccessToken(): Promise<string> {
  if (accessToken && accessToken.expiresAt > Date.now() + 60_000) return accessToken.value
  const response = await budgetedFetch(SERVICE, `${BASE_URL}/token`, {
    headers: { Authorization: `Bearer ${await authToken()}` },
  })
  if (!response.ok) throw new Error(`Apple Maps token request failed: ${response.status}`)
  const data = (await response.json()) as { accessToken: string; expiresInSeconds: number }
  accessToken = { value: data.accessToken, expiresAt: Date.now() + data.expiresInSeconds * 1000 }
  return data.accessToken
}

/** A place by its Apple Place ID, or null when Apple has no such place. */
export async function lookupApplePlace(id: string, language?: string): Promise<ApplePlace | null> {
  const url = new URL(`${BASE_URL}/place/${encodeURIComponent(id)}`)
  if (language) url.searchParams.set('lang', language)
  const response = await budgetedFetch(SERVICE, url, {
    headers: { Authorization: `Bearer ${await currentAccessToken()}` },
  })
  if (response.status === 404) return null
  if (!response.ok) {
    logError(`Apple Maps place lookup failed: ${response.status}`)
    return null
  }
  const place = (await response.json()) as AppleApiPlace
  return {
    id: place.id,
    name: place.name,
    lat: place.coordinate.latitude,
    lng: place.coordinate.longitude,
    address: place.formattedAddressLines?.join(', ') || null,
  }
}

/** Follows a short guide link to the canonical one that carries the guide, staying on Apple's hosts. */
export async function expandGuideLink(url: URL, isAllowed: (url: URL) => boolean): Promise<URL | null> {
  let current = url
  for (let hop = 0; hop < 3; hop++) {
    const response = await fetch(current, { redirect: 'manual' })
    const location = response.headers.get('location')
    if (!location) return current
    current = new URL(location, current)
    if (!isAllowed(current)) return null
  }
  return current
}
