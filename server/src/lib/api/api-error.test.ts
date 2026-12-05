import { describe, expect, test } from 'bun:test'
import { Value } from '@sinclair/typebox/value'
import { apiError, fromUpstreamError } from './api-error'
import { ErrorResponseSchema } from '../../types/api-response.types'

describe('apiError', () => {
  test('mirrors the message under the legacy error key', () => {
    expect(apiError('Not found')).toEqual({ message: 'Not found', error: 'Not found' })
  })

  test('carries a machine code when given one', () => {
    expect(apiError('Too large', 'SNAPSHOT_TOO_LARGE')).toEqual({ message: 'Too large', error: 'Too large', code: 'SNAPSHOT_TOO_LARGE' })
  })

  test('matches the documented schema', () => {
    expect(Value.Check(ErrorResponseSchema, apiError('x', 'Y'))).toBe(true)
  })
})

describe('fromUpstreamError', () => {
  test('lifts a legacy error key into message', () => {
    expect(fromUpstreamError({ error: 'Point not found in graph' }, 'Upstream error: 400')).toEqual({
      message: 'Point not found in graph',
      error: 'Point not found in graph',
    })
  })

  test('prefers message and keeps other fields', () => {
    expect(fromUpstreamError({ message: 'Bad bbox', code: 'BBOX', limit: 5 }, 'x')).toEqual({
      message: 'Bad bbox',
      error: 'Bad bbox',
      code: 'BBOX',
      limit: 5,
    })
  })

  test('falls back when the body says nothing', () => {
    expect(fromUpstreamError(null, 'Upstream error: 502')).toEqual({ message: 'Upstream error: 502', error: 'Upstream error: 502' })
  })
})
