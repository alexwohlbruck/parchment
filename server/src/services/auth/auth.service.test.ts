import { describe, test, expect, mock, afterEach } from 'bun:test'
import { PermissionId } from '../../types/auth.types'

// getPermissions with isSelfHosted override tested via DB integration tests.
// We verify the override path separately because it reads from DB.

describe('getPermissions (self-hosted override)', () => {
  test('returns all permissions when isSelfHosted is true', async () => {
    const allPermIds = [
      'places:read',
      'places:write',
      'premium:data_providers',
      'premium:layers',
      'admin:settings',
    ]

    mock.module('../../config', () => ({
      appName: 'Parchment',
      origins: { clientHostname: 'localhost', clientOrigin: 'http://localhost:5173', serverOrigin: 'http://localhost:5000' },
      isSelfHosted: true,
      billing: { enabled: false },
      registrationMode: 'invite',
    }))

    mock.module('../../db', () => ({
      db: {
        select: () => ({
          from: () => allPermIds.map((id) => ({ id })),
        }),
      },
    }))

    // Force re-import to pick up mocked config
    const auth = await import('./permissions.service')
    const result = await auth.getPermissions('any-user-id')
    expect(result).toEqual(allPermIds)
  })
})

describe('sendEmailVerificationCode', () => {
  const debug = mock((..._args: unknown[]) => undefined)
  const nodeEnv = process.env.NODE_ENV

  mock.module('../email/mailer.service', () => ({ sendMail: async () => undefined }))
  mock.module('../user/user-preferences.service', () => ({
    resolveEmailLanguage: async () => 'en-US',
  }))
  mock.module('../../lib/logger', () => ({
    logger: { info: () => {}, warn: () => {}, debug, error: () => {} },
  }))

  afterEach(() => {
    process.env.NODE_ENV = nodeEnv
    debug.mockClear()
  })

  const loggedCode = () => JSON.stringify(debug.mock.calls).includes('12345678')

  test('logs the code for local development', async () => {
    process.env.NODE_ENV = 'development'
    const { sendEmailVerificationCode } = await import('./auth.service')
    await sendEmailVerificationCode('user@parchment.test', '12345678')
    expect(loggedCode()).toBe(true)
  })

  test.each(['production', '', 'staging'])('keeps the code out of the log when NODE_ENV is %p', async (env) => {
    process.env.NODE_ENV = env
    const { sendEmailVerificationCode } = await import('./auth.service')
    await sendEmailVerificationCode('user@parchment.test', '12345678')
    expect(loggedCode()).toBe(false)
  })
})
