import { expect, test } from 'bun:test'
import { generateKeyPairSync, verify } from 'node:crypto'
import { serviceAccountAssertion, versionCodes } from './google-play'

test('serviceAccountAssertion signs an RS256 assertion for the Play scope', () => {
  const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
  const pem = privateKey.export({ type: 'pkcs8', format: 'pem' }).toString()
  const [header, payload, signature] = serviceAccountAssertion({ client_email: 'ci@example.iam', private_key: pem }, 1_000).split('.')

  expect(JSON.parse(Buffer.from(payload, 'base64url').toString())).toEqual({
    iss: 'ci@example.iam',
    scope: 'https://www.googleapis.com/auth/androidpublisher',
    aud: 'https://oauth2.googleapis.com/token',
    iat: 1_000,
    exp: 4_600,
  })
  expect(verify('sha256', Buffer.from(`${header}.${payload}`), publicKey, Buffer.from(signature, 'base64url'))).toBe(true)
})

test('versionCodes merges bundles, APKs and track releases', () => {
  const tracks = [{ track: 'internal', releases: [{ versionCodes: ['28111', '10029000'] }] }, { track: 'wear:internal' }]
  expect(versionCodes([{ versionCode: 10029000 }], [{ versionCode: 28110 }], tracks)).toEqual([28110, 28111, 10029000])
})
