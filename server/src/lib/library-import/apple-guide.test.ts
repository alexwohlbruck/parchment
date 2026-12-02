import { describe, expect, test } from 'bun:test'
import { AppleGuideError, decodeAppleGuide, guidePayload, isAppleGuideHost } from './apple-guide'

function varint(value: bigint): number[] {
  const out: number[] = []
  do {
    let byte = Number(value & 0x7fn)
    value >>= 7n
    if (value > 0n) byte |= 0x80
    out.push(byte)
  } while (value > 0n)
  return out
}

function field(number: number, body: number[]): number[] {
  return [...varint(BigInt((number << 3) | 2)), ...varint(BigInt(body.length)), ...body]
}

function guide(name: string, muids: bigint[]): string {
  const bytes = [
    ...field(1, [...new TextEncoder().encode(name)]),
    ...muids.flatMap(muid => field(2, [...varint(8n), ...varint(1n), ...varint(16n), ...varint(muid)])),
  ]
  return Buffer.from(bytes).toString('base64')
}

describe('decodeAppleGuide', () => {
  test('reads the name and every place as an Apple Place ID', () => {
    const decoded = decodeAppleGuide(guide('Café crawl', [0x63802885c8189b2bn, 0x1an]))
    expect(decoded).toEqual({ name: 'Café crawl', placeIds: ['I63802885C8189B2B', 'I1A'] })
  })

  test('refuses a payload with no places', () => {
    expect(() => decodeAppleGuide(guide('Empty', []))).toThrow(AppleGuideError)
  })

  test('refuses something that is not a guide', () => {
    expect(() => decodeAppleGuide(Buffer.from('hello world').toString('base64'))).toThrow(AppleGuideError)
  })
})

describe('guidePayload', () => {
  test('reads both link forms and keeps base64 plus signs', () => {
    expect(guidePayload(new URL('https://maps.apple.com/guides?user=ab+c%2Bd'))).toBe('ab+c+d')
    expect(guidePayload(new URL('https://guides.apple.com/?ug=xyz'))).toBe('xyz')
    expect(guidePayload(new URL('https://maps.apple/ug/short'))).toBeNull()
  })

  test('only accepts Apple hosts over https', () => {
    expect(isAppleGuideHost(new URL('https://maps.apple/ug/x'))).toBe(true)
    expect(isAppleGuideHost(new URL('https://maps.apple.com.evil.com/'))).toBe(false)
    expect(isAppleGuideHost(new URL('http://maps.apple.com/guides'))).toBe(false)
  })
})
