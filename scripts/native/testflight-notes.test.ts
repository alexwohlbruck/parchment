import { expect, test } from 'bun:test'
import { generateKeyPairSync, verify } from 'node:crypto'
import { ascToken } from './testflight-notes'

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
