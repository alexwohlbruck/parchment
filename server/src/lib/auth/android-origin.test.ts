import { describe, expect, test } from 'bun:test'
import { androidAppOrigin, androidAppOrigins } from './android-origin'

const fingerprint =
  'FA:CA:9A:44:14:C0:E6:A4:9A:3D:50:C9:9E:20:55:94:85:07:8B:41:B9:C9:BB:BE:4C:88:6E:2C:3D:25:71:42'

describe('androidAppOrigin', () => {
  test('encodes the certificate hash as unpadded base64url', () => {
    expect(androidAppOrigin(fingerprint)).toBe(
      'android:apk-key-hash:-sqaRBTA5qSaPVDJniBVlIUHi0G5ybu-TIhuLD0lcUI',
    )
  })

  test('accepts a fingerprint without colons', () => {
    expect(androidAppOrigin(fingerprint.replace(/:/g, ''))).toBe(
      androidAppOrigin(fingerprint),
    )
  })

  test('rejects anything that is not a SHA-256 fingerprint', () => {
    expect(() => androidAppOrigin('FA:CA')).toThrow()
  })
})

describe('androidAppOrigins', () => {
  test('reads a comma-separated list and skips blanks', () => {
    expect(androidAppOrigins(` ${fingerprint}, ,`)).toEqual([
      androidAppOrigin(fingerprint),
    ])
  })

  test('is empty when unset', () => {
    expect(androidAppOrigins(undefined)).toEqual([])
  })
})
