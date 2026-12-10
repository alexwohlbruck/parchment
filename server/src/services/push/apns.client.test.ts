import { describe, test, expect } from 'bun:test'
import { generateKeyPairSync, verify } from 'node:crypto'
import { signApnsJwt } from './apns.client'

describe('signApnsJwt', () => {
  test('signs an ES256 token APNs can verify with the key id and team', () => {
    const { privateKey, publicKey } = generateKeyPairSync('ec', { namedCurve: 'P-256' })
    const pem = privateKey.export({ type: 'pkcs8', format: 'pem' }).toString()
    const jwt = signApnsJwt(
      { keyId: 'ABC123DEFG', teamId: 'TEAM123456', privateKey: pem, bundleId: 'app.parchment.ios' },
      1_700_000_000_000,
    )
    const [header, claims, signature] = jwt.split('.')
    expect(JSON.parse(Buffer.from(header, 'base64url').toString())).toEqual({ alg: 'ES256', kid: 'ABC123DEFG' })
    expect(JSON.parse(Buffer.from(claims, 'base64url').toString())).toEqual({ iss: 'TEAM123456', iat: 1_700_000_000 })
    const valid = verify(
      'sha256',
      Buffer.from(`${header}.${claims}`),
      { key: publicKey, dsaEncoding: 'ieee-p1363' },
      Buffer.from(signature, 'base64url'),
    )
    expect(valid).toBe(true)
  })
})
