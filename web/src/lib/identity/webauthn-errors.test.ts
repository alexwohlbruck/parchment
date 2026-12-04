import { describe, it, expect } from 'vitest'
import { friendlyWebAuthnError, isUserCancellation } from './webauthn-errors'

const named = (name: string, message = 'raw') =>
  Object.assign(new Error(message), { name })

describe('isUserCancellation', () => {
  it('is true for a dismissed or aborted prompt only', () => {
    expect(isUserCancellation(named('NotAllowedError'))).toBe(true)
    expect(isUserCancellation(named('AbortError'))).toBe(true)
    expect(isUserCancellation(named('SecurityError'))).toBe(false)
    expect(isUserCancellation('NotAllowedError')).toBe(false)
  })
})

describe('friendlyWebAuthnError', () => {
  it('maps the known failures to plain messages', () => {
    expect(friendlyWebAuthnError(named('NotAllowedError'))).toBe(
      'Cancelled. Try again.',
    )
    expect(friendlyWebAuthnError(named('InvalidStateError'))).toBe(
      'This passkey is already added.',
    )
    expect(friendlyWebAuthnError(named('NotSupportedError'))).toBe(
      "Your device doesn't support passkeys.",
    )
    expect(friendlyWebAuthnError(named('SecurityError'))).toBe(
      'Your browser blocked the prompt.',
    )
  })

  it('passes other errors through and covers non-errors', () => {
    expect(friendlyWebAuthnError(named('Error', 'boom'))).toBe('boom')
    expect(friendlyWebAuthnError(null)).toBe('Something went wrong.')
  })
})
