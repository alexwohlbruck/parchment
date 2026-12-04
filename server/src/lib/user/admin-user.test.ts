import { describe, expect, test } from 'bun:test'
import type { User } from '../../schema/users.schema'
import { toAdminUser } from './admin-user'

const row: User = {
  id: 'u1',
  email: 'ada@example.test',
  firstName: 'Ada',
  lastName: 'Lovelace',
  picture: null,
  alias: 'ada',
  signingKey: 'sig-pub',
  encryptionKey: 'enc-pub',
  kmVersion: 3,
  polarCustomerId: 'polar_1',
  onboardingCompletedAt: null,
  createdAt: new Date('2026-01-01'),
  updatedAt: new Date('2026-01-02'),
}

describe('toAdminUser', () => {
  test('keeps the profile and drops keys, billing and key-rotation state', () => {
    const user = toAdminUser({ ...row, roles: [{ id: 'admin', name: 'Admin', description: 'All' } as never] })

    expect(user).toEqual({
      id: 'u1',
      email: 'ada@example.test',
      firstName: 'Ada',
      lastName: 'Lovelace',
      alias: 'ada',
      picture: null,
      createdAt: new Date('2026-01-01'),
      onboardingCompletedAt: null,
      roles: [{ id: 'admin', name: 'Admin' }],
    })
  })
})
