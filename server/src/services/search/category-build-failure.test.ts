import { describe, test, expect, mock } from 'bun:test'

let failSpanish = true
const translate = mock((language: string) => {
  if (failSpanish && language.startsWith('es')) throw new Error('missing locale')
  return (key: string) => key
})
mock.module('../../lib/i18n/translate', () => ({ translate }))

const logError = mock(() => {})
mock.module('../../lib/logger', () => ({
  logError,
  logWarn: () => {},
  logger: { info: () => {}, warn: () => {}, debug: () => {}, error: () => {} },
}))

const { CategoryService } = await import('./category.service')

describe('a failed category build', () => {
  test('is logged, serves the English list, and is not rebuilt on every call', () => {
    const service = new CategoryService()
    const english = service.loadCategories('en-US')

    const first = service.loadCategories('es-ES')
    const builds = translate.mock.calls.length
    const second = service.loadCategories('es-ES')

    expect(logError).toHaveBeenCalledTimes(1)
    expect(first).toBe(english)
    expect(second).toBe(english)
    expect(translate.mock.calls.length).toBe(builds)
  })

  test('is retried once the backoff passes', () => {
    const service = new CategoryService()
    failSpanish = false
    const realNow = Date.now
    try {
      Date.now = () => realNow() + 10 * 60 * 1000
      const spanish = service.loadCategories('es-ES')
      expect(spanish).not.toBe(service.loadCategories('en-US'))
      expect(spanish.length).toBeGreaterThan(100)
    } finally {
      Date.now = realNow
    }
  })
})
