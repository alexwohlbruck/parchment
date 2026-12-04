import { describe, expect, test } from 'bun:test'
import { bootstrapAdmin } from './bootstrap-admin'

describe('bootstrapAdmin', () => {
  test('refuses to guess an email', () => {
    expect(() => bootstrapAdmin({}, [])).toThrow(/SEED_EMAIL/)
  })

  test('reads the environment', () => {
    expect(bootstrapAdmin({ SEED_EMAIL: 'admin@example.test', SEED_FIRST_NAME: 'Ada' }, [])).toEqual({
      email: 'admin@example.test',
      firstName: 'Ada',
      lastName: null,
      picture: null,
    })
  })

  test('prefers the e2e tester email', () => {
    const admin = bootstrapAdmin({ APP_TESTER_EMAIL: 'tester@example.test', SEED_EMAIL: 'admin@example.test' }, [])
    expect(admin.email).toBe('tester@example.test')
  })

  test('falls back to positional arguments', () => {
    expect(bootstrapAdmin({}, ['Ada', 'Lovelace', 'ada@example.test', 'https://example.test/a.png'])).toEqual({
      email: 'ada@example.test',
      firstName: 'Ada',
      lastName: 'Lovelace',
      picture: 'https://example.test/a.png',
    })
  })

  test('treats empty variables as unset', () => {
    expect(bootstrapAdmin({ APP_TESTER_EMAIL: '', SEED_EMAIL: '' }, ['', '', 'ada@example.test']).email).toBe(
      'ada@example.test',
    )
  })
})
