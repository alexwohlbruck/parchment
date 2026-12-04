import type { Ref } from 'vue'

/**
 * Wraps an async operation in a busy/error lifecycle so dialog buttons can
 * disable themselves during the in-flight ceremony without every handler
 * repeating the try/finally boilerplate.
 *
 * Usage:
 *   const run = useBusyOperation(busyFlag, errorRef)
 *   await run(async () => {
 *     const result = await identityStore.enrollPasskey('')
 *     if (!result.success) errorRef.value = result.error
 *   })
 *
 * - Sets `busy` true and clears `error` before invoking `fn`.
 * - Always resets `busy` on return, even if `fn` throws.
 * - Re-throws so callers can still bail out; it doesn't swallow.
 */
export function useBusyOperation(
  busy: Ref<boolean>,
  error: Ref<string | null>,
) {
  return async <T>(fn: () => Promise<T>): Promise<T> => {
    busy.value = true
    error.value = null
    try {
      return await fn()
    } finally {
      busy.value = false
    }
  }
}
