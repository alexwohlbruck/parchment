import { describe, expect, test } from 'bun:test'
import { isUniqueViolation } from './unique-violation'

describe('isUniqueViolation', () => {
  test('reads the code off the driver error', () => {
    expect(isUniqueViolation({ code: '23505' })).toBe(true)
  })

  test('reads the code off a wrapped cause', () => {
    expect(isUniqueViolation({ cause: { code: '23505' } })).toBe(true)
  })

  test('rejects other errors and non-errors', () => {
    expect(isUniqueViolation({ code: '23503' })).toBe(false)
    expect(isUniqueViolation(new Error('boom'))).toBe(false)
    expect(isUniqueViolation(null)).toBe(false)
  })
})
