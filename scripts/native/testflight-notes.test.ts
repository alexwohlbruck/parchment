import { expect, test } from 'bun:test'
import { generateKeyPairSync, verify } from 'node:crypto'
import { ascToken, buildQuery } from './testflight-notes'

test('ascToken signs an ES256 token App Store Connect accepts', () => {
  const { privateKey, publicKey } = generateKeyPairSync('ec', { namedCurve: 'prime256v1' })
  const pem = privateKey.export({ type: 'pkcs8', format: 'pem' }).toString()
  const token = ascToken('KEY123', 'issuer-uuid', pem, 1_000)
  const [header, payload, signature] = token.split('.')

  expect(JSON.parse(Buffer.from(header, 'base64url').toString())).toEqual({ alg: 'ES256', kid: 'KEY123', typ: 'JWT' })
  expect(JSON.parse(Buffer.from(payload, 'base64url').toString())).toEqual({
    iss: 'issuer-uuid',
    iat: 1_000,
    exp: 2_200,
    aud: 'appstoreconnect-v1',
  })
  const raw = Buffer.from(signature, 'base64url')
  expect(raw.length).toBe(64)
  expect(verify('sha256', Buffer.from(`${header}.${payload}`), { key: publicKey, dsaEncoding: 'ieee-p1363' }, raw)).toBe(true)
})

test('buildQuery finds the build for one platform', () => {
  const query = new URLSearchParams(buildQuery('123', '0.29.0', '10029000', 'MAC_OS').split('?')[1])
  expect(Object.fromEntries(query)).toEqual({
    'filter[app]': '123',
    'filter[version]': '10029000',
    'filter[preReleaseVersion.version]': '0.29.0',
    'filter[preReleaseVersion.platform]': 'MAC_OS',
    limit: '1',
  })
  expect(buildQuery('123', '0.29.0', '10029000')).toContain('filter[preReleaseVersion.platform]=IOS')
})
