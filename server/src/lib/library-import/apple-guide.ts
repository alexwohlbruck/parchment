/**
 * A shared Apple Maps guide link carries the whole guide in its query string:
 * base64 protobuf with the name in field 1 and one `{ 2: muid }` entry per
 * place in field 2. Apple doesn't document it, so anything unexpected throws.
 */

export interface AppleGuide {
  name: string | null
  /** Apple Place IDs, "I" followed by the muid in hex. */
  placeIds: string[]
}

export class AppleGuideError extends Error {}

const GUIDE_HOSTS = ['maps.apple', 'maps.apple.com', 'guides.apple.com', 'collections.apple.com']

export function isAppleGuideHost(url: URL): boolean {
  return url.protocol === 'https:' && GUIDE_HOSTS.includes(url.hostname)
}

/** The encoded guide in a canonical link, or null for a short link that has to be followed first. */
export function guidePayload(url: URL): string | null {
  const payload = url.searchParams.get('user') ?? url.searchParams.get('ug')
  // URLSearchParams turns '+' into a space; in base64 it was always a '+'.
  return payload ? payload.replace(/ /g, '+') : null
}

function base64Bytes(payload: string): Uint8Array {
  const normalized = payload.replace(/-/g, '+').replace(/_/g, '/')
  try {
    return new Uint8Array(Buffer.from(normalized, 'base64'))
  } catch {
    throw new AppleGuideError('Not base64')
  }
}

function readVarint(bytes: Uint8Array, start: number): [bigint, number] {
  let value = 0n
  let shift = 0n
  for (let i = start; i < bytes.length; i++) {
    value |= BigInt(bytes[i] & 0x7f) << shift
    if ((bytes[i] & 0x80) === 0) return [value, i + 1]
    shift += 7n
  }
  throw new AppleGuideError('Truncated varint')
}

function placeIdIn(bytes: Uint8Array): string | null {
  let i = 0
  while (i < bytes.length) {
    const [tag, afterTag] = readVarint(bytes, i)
    if ((tag & 7n) !== 0n) throw new AppleGuideError('Unexpected place entry')
    const [value, next] = readVarint(bytes, afterTag)
    if (tag >> 3n === 2n) return `I${value.toString(16).toUpperCase()}`
    i = next
  }
  return null
}

export function decodeAppleGuide(payload: string): AppleGuide {
  const bytes = base64Bytes(payload)
  let name: string | null = null
  const placeIds: string[] = []
  let i = 0
  while (i < bytes.length) {
    const [tag, afterTag] = readVarint(bytes, i)
    const field = tag >> 3n
    const wire = tag & 7n
    if (wire === 0n) {
      i = readVarint(bytes, afterTag)[1]
      continue
    }
    if (wire !== 2n) throw new AppleGuideError(`Unexpected wire type ${wire}`)
    const [length, start] = readVarint(bytes, afterTag)
    const end = start + Number(length)
    if (end > bytes.length) throw new AppleGuideError('Truncated field')
    const body = bytes.subarray(start, end)
    if (field === 1n) name = new TextDecoder().decode(body).trim() || null
    if (field === 2n) {
      const id = placeIdIn(body)
      if (id) placeIds.push(id)
    }
    i = end
  }
  if (placeIds.length === 0) throw new AppleGuideError('No places')
  return { name, placeIds }
}
