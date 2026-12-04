/**
 * True if the given error is a user-cancelled WebAuthn prompt (closed
 * the biometric sheet, hit escape, tapped outside, etc.). Callers
 * should generally *skip* error toasts for this case — the user
 * intentionally backed out and already knows.
 */
export function isUserCancellation(err: unknown): boolean {
  return (
    err instanceof Error &&
    (err.name === 'NotAllowedError' || err.name === 'AbortError')
  )
}

/**
 * Map WebAuthn DOMException names to short, plain-English messages.
 * The `Cancelled. Try again.` string is intentionally friendly — if a
 * caller DOES decide to surface it (e.g. inline in a dialog where the
 * user should retry, not as a toast), this is what they show.
 */
export function friendlyWebAuthnError(err: unknown): string {
  if (err instanceof Error) {
    if (isUserCancellation(err)) {
      return 'Cancelled. Try again.'
    }
    if (err.name === 'InvalidStateError') {
      return 'This passkey is already added.'
    }
    if (err.name === 'NotSupportedError') {
      return "Your device doesn't support passkeys."
    }
    if (err.name === 'SecurityError') {
      return 'Your browser blocked the prompt.'
    }
    return err.message
  }
  return 'Something went wrong.'
}
