/**
 * One request at a time, where asking again replaces the ask before it. A
 * replaced call resolves to `SUPERSEDED`: unlike a failure, a better answer is coming.
 */

import { onScopeDispose, ref } from 'vue'

/** What a call resolves to when a newer one took its place. */
export const SUPERSEDED = Symbol('superseded')

/** Cancelled, rather than failed — including our own `RouteSnapAborted` and axios's `CanceledError`. */
function isAbort(error: unknown): boolean {
  const name = (error as Error | undefined)?.name
  return !!name && (name.includes('Abort') || name === 'CanceledError')
}

export function useLatestRequest(label: string) {
  /**
   * Follows the newest request only: a superseded one clearing this would
   * say the engine had finished while its answer was still on the way.
   */
  const pending = ref(false)
  let controller: AbortController | undefined

  async function run<T>(
    task: (signal: AbortSignal) => Promise<T>,
  ): Promise<T | undefined | typeof SUPERSEDED> {
    controller?.abort()
    const mine = new AbortController()
    controller = mine
    pending.value = true
    try {
      return await task(mine.signal)
    } catch (error) {
      if (isAbort(error)) return SUPERSEDED
      console.error(`[canvas] ${label}`, error)
      return undefined
    } finally {
      if (controller === mine) {
        pending.value = false
        controller = undefined
      }
    }
  }

  function abort() {
    controller?.abort()
    controller = undefined
    pending.value = false
  }

  onScopeDispose(abort)

  return { pending, run, abort }
}
