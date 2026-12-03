import { describe, test, expect, mock, beforeEach } from 'bun:test'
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
